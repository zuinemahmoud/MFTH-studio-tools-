package com.example.midi

import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MidiTargetInstrument(val id: String, val label: String) {
    SYNTH("synth", "Synthé"),
    BASS("bass", "Basse"),
    DRUMS("drums", "Batterie"),
}

data class MidiDeviceSummary(
    val id: Int,
    val name: String,
    val manufacturer: String,
    val outputPortCount: Int,
)

data class MidiControllerState(
    val midiSupported: Boolean = false,
    val devices: List<MidiDeviceSummary> = emptyList(),
    val connectedDeviceId: Int? = null,
    val connectedDeviceName: String? = null,
    val target: MidiTargetInstrument = MidiTargetInstrument.SYNTH,
    val lastEventLabel: String = "Aucun événement MIDI reçu",
    val eventsReceived: Long = 0L,
    val statusMessage: String = "",
)

sealed interface ParsedMidiEvent {
    data class NoteOn(val channel: Int, val note: Int, val velocity: Int) : ParsedMidiEvent
    data class NoteOff(val channel: Int, val note: Int) : ParsedMidiEvent
    data class ControlChange(val channel: Int, val controller: Int, val value: Int) : ParsedMidiEvent
    data object TransportStart : ParsedMidiEvent
    data object TransportStop : ParsedMidiEvent
}

/**
 * Parseur temps réel du flux MIDI brut (gère Note On/Off, vélocité 0, CC, Start/Stop et Running Status).
 */
object MidiMessageParser {
    fun parseBytes(msg: ByteArray, offset: Int, count: Int): List<ParsedMidiEvent> {
        val out = mutableListOf<ParsedMidiEvent>()
        var i = offset
        val end = (offset + count).coerceAtMost(msg.size)
        var runningStatus = 0

        while (i < end) {
            val b = msg[i].toInt() and 0xFF
            if (b >= 0xF8) {
                when (b) {
                    0xFA -> out.add(ParsedMidiEvent.TransportStart)
                    0xFC -> out.add(ParsedMidiEvent.TransportStop)
                }
                i++
                continue
            }
            val status: Int
            if (b and 0x80 != 0) {
                status = b
                i++
                if (status < 0xF0) runningStatus = status
            } else {
                status = runningStatus
            }
            if (status == 0) {
                i++
                continue
            }
            val type = status and 0xF0
            val ch = status and 0x0F
            when (type) {
                0x90 -> {
                    if (i + 1 >= end) break
                    val note = msg[i].toInt() and 0x7F
                    val vel = msg[i + 1].toInt() and 0x7F
                    i += 2
                    if (vel == 0) out.add(ParsedMidiEvent.NoteOff(ch, note))
                    else out.add(ParsedMidiEvent.NoteOn(ch, note, vel))
                }
                0x80 -> {
                    if (i + 1 >= end) break
                    val note = msg[i].toInt() and 0x7F
                    i += 2
                    out.add(ParsedMidiEvent.NoteOff(ch, note))
                }
                0xB0 -> {
                    if (i + 1 >= end) break
                    val cc = msg[i].toInt() and 0x7F
                    val valByte = msg[i + 1].toInt() and 0x7F
                    i += 2
                    out.add(ParsedMidiEvent.ControlChange(ch, cc, valByte))
                }
                0xC0, 0xD0 -> i += 1
                0xA0, 0xE0 -> i += 2
                else -> i++
            }
        }
        return out
    }
}

/**
 * Contrôleur MIDI matériel/virtuel natif basé sur `android.media.midi.MidiManager`.
 * Aucune permission supplémentaire requise pour les claviers et contrôleurs USB/virtuels.
 */
class AndroidMidiController(
    context: Context,
    private val onEvent: (ParsedMidiEvent, MidiTargetInstrument) -> Unit,
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val hasMidiFeature = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)
    private val midiManager: MidiManager? = if (hasMidiFeature) {
        appContext.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    } else null

    private var openDevice: MidiDevice? = null
    private var openPort: MidiOutputPort? = null
    private var deviceInfos: List<MidiDeviceInfo> = emptyList()

    private val _state = MutableStateFlow(
        MidiControllerState(
            midiSupported = midiManager != null,
            statusMessage = if (midiManager != null) {
                "Prêt · branchez un clavier ou pad USB-MIDI"
            } else {
                "API MIDI non disponible sur cet appareil"
            },
        ),
    )
    val state: StateFlow<MidiControllerState> = _state.asStateFlow()

    private val receiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            val events = MidiMessageParser.parseBytes(msg, offset, count)
            val target = _state.value.target
            events.forEach { evt ->
                onEvent(evt, target)
                val label = when (evt) {
                    is ParsedMidiEvent.NoteOn -> "Note ON #${evt.note} · vél ${evt.velocity} (canal ${evt.channel + 1})"
                    is ParsedMidiEvent.NoteOff -> "Note OFF #${evt.note} (canal ${evt.channel + 1})"
                    is ParsedMidiEvent.ControlChange -> "CC #${evt.controller} → ${evt.value}"
                    ParsedMidiEvent.TransportStart -> "Transport START reçu"
                    ParsedMidiEvent.TransportStop -> "Transport STOP reçu"
                }
                _state.update { it.copy(lastEventLabel = label, eventsReceived = it.eventsReceived + 1) }
            }
        }
    }

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) {
            refreshDevices()
        }

        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            if (_state.value.connectedDeviceId == device.id) {
                disconnect()
            }
            refreshDevices()
        }
    }

    init {
        midiManager?.registerDeviceCallback(deviceCallback, handler)
        refreshDevices()
    }

    fun setTarget(target: MidiTargetInstrument) {
        _state.update { it.copy(target = target) }
    }

    @Suppress("DEPRECATION")
    fun refreshDevices() {
        val mm = midiManager ?: return
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mm.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        } else {
            mm.devices.toList()
        }
        deviceInfos = infos.filter { it.outputPortCount > 0 }
        val summaries = deviceInfos.map { info ->
            val props = info.properties
            val name = props.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: props.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
                ?: "Périphérique MIDI #${info.id}"
            val mfg = props.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER).orEmpty()
            MidiDeviceSummary(info.id, name, mfg, info.outputPortCount)
        }
        _state.update {
            it.copy(
                devices = summaries,
                statusMessage = if (summaries.isEmpty()) {
                    "Aucun contrôleur MIDI d'entrée détecté"
                } else {
                    "${summaries.size} périphérique(s) MIDI détecté(s)"
                },
            )
        }
    }

    fun connect(deviceId: Int) {
        val mm = midiManager ?: return
        val info = deviceInfos.firstOrNull { it.id == deviceId } ?: return
        disconnect()
        val devName = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI #$deviceId"
        _state.update { it.copy(statusMessage = "Connexion à $devName…") }
        mm.openDevice(
            info,
            { device ->
                if (device == null) {
                    _state.update { it.copy(statusMessage = "Impossible d'ouvrir $devName") }
                    return@openDevice
                }
                val port = device.openOutputPort(0)
                if (port == null) {
                    device.close()
                    _state.update { it.copy(statusMessage = "Aucun port de sortie sur $devName") }
                    return@openDevice
                }
                port.connect(receiver)
                openDevice = device
                openPort = port
                _state.update {
                    it.copy(
                        connectedDeviceId = deviceId,
                        connectedDeviceName = devName,
                        statusMessage = "Connecté à $devName",
                    )
                }
            },
            handler,
        )
    }

    fun disconnect() {
        runCatching { openPort?.disconnect(receiver) }
        runCatching { openPort?.close() }
        runCatching { openDevice?.close() }
        openPort = null
        openDevice = null
        _state.update {
            it.copy(
                connectedDeviceId = null,
                connectedDeviceName = null,
                statusMessage = if (it.midiSupported) "Déconnecté" else it.statusMessage,
            )
        }
    }

    fun release() {
        disconnect()
        runCatching { midiManager?.unregisterDeviceCallback(deviceCallback) }
    }
}
