package com.example.composer

import com.example.ai.MicroLlmComposer
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.instruments.BassPreset
import com.example.instruments.BassStep
import com.example.instruments.SynthPreset
import com.example.instruments.SynthStep
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.ProjectState
import com.example.sequencer.defaultPadsForKit
import kotlin.random.Random

/**
 * Packs éditoriaux permettant de filtrer rapidement les projets prêts à jouer.
 */
enum class StylePack(val id: String, val label: String) {
    ALL("all", "Tous"),
    CLUB("club", "Club"),
    URBAN("urban", "Urbain"),
    SUN("sun", "Soleil"),
    CHILL("chill", "Chill & Monde"),
}

/**
 * Définition complète d'un style musical prêt à jouer sans Internet.
 */
data class StyleTemplate(
    val id: String,
    val name: String,
    val mood: String,
    val bpm: Int,
    val swingPercent: Int,
    val kitType: DrumKitType,
    val rootNote: Int,
    val scale: MusicalScale,
    val bassPreset: BassPreset,
    val synthPreset: SynthPreset,
    val drumGrids: Map<Int, String>,     // padIndex -> chaîne 16 pas ('X','x','g','.')
    val bassSpec: String,                // notation compacte "0:36a,6:39s,..."
    val synthSpec: String,               // notation compacte "0:0C,4:3C,8:4,..."
    val activeFx: List<Pair<MixerBus, FxType>>,
    val accentTag: String,
    val pack: StylePack = StylePack.CLUB,
)

object StyleTemplates {

    val allStyles: List<StyleTemplate> = listOf(
        StyleTemplate(
            id = "trap",
            name = "Trap",
            mood = "Sombre · 808 · Hats rapides",
            bpm = 140,
            swingPercent = 52,
            kitType = DrumKitType.TRAP,
            rootNote = 0,
            scale = MusicalScale.PHRYGIAN,
            bassPreset = BassPreset.SUB_808,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X......X..X.....",
                1 to "....X.......X...",
                2 to "x.xxx.xxx.xxxxxx",
                3 to "......x.......x.",
            ),
            bassSpec = "0:36a,7:36,10:37s,14:43",
            synthSpec = "0:0,2:1,4:0,7:4,8:0,11:1,14:2",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "140 BPM",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "boom_bap",
            name = "Boom Bap",
            mood = "Classique · Swing chaud",
            bpm = 92,
            swingPercent = 62,
            kitType = DrumKitType.LOFI,
            rootNote = 5,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.FUNK,
            synthPreset = SynthPreset.KEYS,
            drumGrids = mapOf(
                0 to "X..x...X..X.....",
                1 to "....X.......X..g",
                2 to "x.x.x.x.x.x.x.x.",
                3 to "..............x.",
            ),
            bassSpec = "0:41a,3:41,7:44,10:41,14:39s",
            synthSpec = "0:0C,6:3C,12:4C",
            activeFx = listOf(MixerBus.DRUMS to FxType.COMPRESSOR, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "92 BPM",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "techno",
            name = "Techno",
            mood = "Indus · 4/4 · Hypnotique",
            bpm = 134,
            swingPercent = 50,
            kitType = DrumKitType.TECHNO,
            rootNote = 9,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.ACID,
            synthPreset = SynthPreset.LEAD,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X..g....X...",
                2 to "..x...x...x...x.",
                3 to "..X...X...X...X.",
            ),
            bassSpec = "0:33a,2:33,3:36,6:33s,8:33a,11:40,14:36",
            synthSpec = "0:0,3:0,6:4,10:1,14:4",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "134 BPM",
        ),
        StyleTemplate(
            id = "house",
            name = "House",
            mood = "Club · Groovy · Lumineux",
            bpm = 124,
            swingPercent = 55,
            kitType = DrumKitType.TR_909,
            rootNote = 2,
            scale = MusicalScale.DORIAN,
            bassPreset = BassPreset.DEEP_HOUSE,
            synthPreset = SynthPreset.KEYS,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X.......X...",
                2 to "..x...x...x...x.",
                3 to "......g.......x.",
            ),
            bassSpec = "0:38a,3:41,6:38,10:45s,14:43",
            synthSpec = "0:0C,3:3C,6:4C,11:2C,14:5C",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.CHORUS),
            accentTag = "124 BPM",
        ),
        StyleTemplate(
            id = "deep_house",
            name = "Deep House",
            mood = "Chaleureux · Accords profonds",
            bpm = 120,
            swingPercent = 56,
            kitType = DrumKitType.TR_909,
            rootNote = 7,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.DEEP_HOUSE,
            synthPreset = SynthPreset.PAD,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....x.......x...",
                2 to "g.x.g.x.g.x.g.x.",
                4 to "..g.......g...g.",
            ),
            bassSpec = "0:43a,6:46,10:43,14:41s",
            synthSpec = "0:0C,8:5C",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.BASS to FxType.SIDECHAIN),
            accentTag = "120 BPM",
        ),
        StyleTemplate(
            id = "acid_house",
            name = "Acid House",
            mood = "303 · Résonant · Slides",
            bpm = 128,
            swingPercent = 54,
            kitType = DrumKitType.TR_909,
            rootNote = 0,
            scale = MusicalScale.PHRYGIAN,
            bassPreset = BassPreset.ACID,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X.......X...",
                2 to "x.X.x.X.x.X.x.X.",
            ),
            bassSpec = "0:36a,2:48s,3:39,5:36a,6:43s,8:36a,10:37,12:48s,14:41a",
            synthSpec = "0:0,4:4,8:1,12:4",
            activeFx = listOf(MixerBus.BASS to FxType.DISTORTION, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "128 BPM",
        ),
        StyleTemplate(
            id = "lofi_chill",
            name = "Lo-Fi Chill",
            mood = "Doux · Détendu · Vinyle",
            bpm = 84,
            swingPercent = 64,
            kitType = DrumKitType.LOFI,
            rootNote = 3,
            scale = MusicalScale.DORIAN,
            bassPreset = BassPreset.PLUCK,
            synthPreset = SynthPreset.AMBIANCE,
            drumGrids = mapOf(
                0 to "X......x..X.....",
                1 to "....X.......X...",
                2 to "x.x.g.x.x.x.g.x.",
            ),
            bassSpec = "0:39,7:43,10:39,14:41s",
            synthSpec = "0:0C,8:3C",
            activeFx = listOf(MixerBus.DRUMS to FxType.BITCRUSHER, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "84 BPM",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "drill",
            name = "Drill",
            mood = "Glides · Tendu · Nocturne",
            bpm = 142,
            swingPercent = 52,
            kitType = DrumKitType.TRAP,
            rootNote = 4,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.SUB_808,
            synthPreset = SynthPreset.BRASS,
            drumGrids = mapOf(
                0 to "X..x...x..X...x.",
                1 to "......X.......X.",
                2 to "x..x..x.x..x..xx",
            ),
            bassSpec = "0:40a,3:40s,7:43s,10:40,13:39s,15:47s",
            synthSpec = "0:0,6:1,8:0,14:4",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "142 BPM",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "afrobeat",
            name = "Afrobeat",
            mood = "Solaire · Syncopé · Dansant",
            bpm = 112,
            swingPercent = 58,
            kitType = DrumKitType.TR_808,
            rootNote = 7,
            scale = MusicalScale.MAJOR,
            bassPreset = BassPreset.FUNK,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X..x..X...X..x..",
                1 to "...X..x..X..x...",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "g..X..g..X..g.x.",
            ),
            bassSpec = "0:43a,3:47,6:48,10:45,14:43",
            synthSpec = "0:0,3:2,6:4,8:5,11:4,14:2",
            activeFx = listOf(MixerBus.SYNTH to FxType.DELAY, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "112 BPM",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "dnb",
            name = "Drum & Bass",
            mood = "172 BPM · Reese · Énergie",
            bpm = 172,
            swingPercent = 50,
            kitType = DrumKitType.TECHNO,
            rootNote = 5,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.REESE,
            synthPreset = SynthPreset.PAD,
            drumGrids = mapOf(
                0 to "X.........X.....",
                1 to "....X.......X...",
                2 to "x.x.x.x.x.x.x.x.",
                3 to "......g..g....g.",
            ),
            bassSpec = "0:29a,6:32s,10:29a,14:36s",
            synthSpec = "0:0C,8:4C",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "172 BPM",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "reggaeton",
            name = "Reggaeton",
            mood = "Dembow · Percussif · Chaud",
            bpm = 96,
            swingPercent = 54,
            kitType = DrumKitType.TR_808,
            rootNote = 9,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.SUB_808,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "...X..X....X..X.",
                2 to "x.x.x.x.x.x.x.x.",
            ),
            bassSpec = "0:33a,3:33,6:36,8:33a,11:33,14:31",
            synthSpec = "0:0,3:3,6:4,8:0,11:2,14:4",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.CHORUS),
            accentTag = "96 BPM",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "maroc_gnawa",
            name = "Maroc Synth",
            mood = "Hijaz · Chaâbi / Gnawa",
            bpm = 118,
            swingPercent = 58,
            kitType = DrumKitType.MOROCCAN,
            rootNote = 2,
            scale = MusicalScale.HIJAZ,
            bassPreset = BassPreset.DEEP_HOUSE,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X.....X.X.....X.",
                1 to "..x.X.....x.X...",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "x..x..x.x..x..x.",
            ),
            bassSpec = "0:38a,6:39,8:42,14:39s",
            synthSpec = "0:0,2:1,3:2,6:1,8:4,10:3,12:2,14:0",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "118 BPM · Maqâm",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "uk_garage",
            name = "UK Garage",
            mood = "2-Step · Swing nerveux · Club",
            bpm = 132,
            swingPercent = 63,
            kitType = DrumKitType.TR_909,
            rootNote = 7,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.DEEP_HOUSE,
            synthPreset = SynthPreset.KEYS,
            drumGrids = mapOf(
                0 to "X.........X.....",
                1 to "....X..g....X...",
                2 to "..x...x...x..xx.",
                3 to "......x.......x.",
            ),
            bassSpec = "0:43a,6:46,9:43s,11:48,14:41",
            synthSpec = "0:0C,3:3C,10:4C,14:5C",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.CHORUS),
            accentTag = "132 BPM",
            pack = StylePack.CLUB,
        ),
        StyleTemplate(
            id = "phonk",
            name = "Phonk",
            mood = "Sombre · 808 saturée · Drift",
            bpm = 138,
            swingPercent = 52,
            kitType = DrumKitType.TRAP,
            rootNote = 5,
            scale = MusicalScale.PHRYGIAN,
            bassPreset = BassPreset.SUB_808,
            synthPreset = SynthPreset.LEAD,
            drumGrids = mapOf(
                0 to "X...x...X..x....",
                1 to "....X.......X...",
                2 to "x.xxx.x.x.xxx.xx",
                3 to "..x.......x...x.",
            ),
            bassSpec = "0:41a,4:41,8:42s,12:41a,14:44",
            synthSpec = "0:0,2:1,4:0,6:4,8:0,10:1,12:3,14:2",
            activeFx = listOf(MixerBus.BASS to FxType.DISTORTION, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "138 BPM",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "amapiano",
            name = "Amapiano",
            mood = "Log Drum · Chaleureux · Swung",
            bpm = 113,
            swingPercent = 61,
            kitType = DrumKitType.TR_808,
            rootNote = 9,
            scale = MusicalScale.DORIAN,
            bassPreset = BassPreset.FUNK,
            synthPreset = SynthPreset.PAD,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "......g...x...g.",
                2 to "x.gx.xg.x.gx.xg.",
                4 to "..x...x...x...x.",
            ),
            bassSpec = "0:33a,6:36,7:38s,10:33,14:40a",
            synthSpec = "0:0C,8:3C,12:4C",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "113 BPM",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "synthwave",
            name = "Synthwave",
            mood = "Rétro 80s · Nappes · Nocturne",
            bpm = 108,
            swingPercent = 50,
            kitType = DrumKitType.TR_909,
            rootNote = 0,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.REESE,
            synthPreset = SynthPreset.BRASS,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X.......X...",
                2 to "..x...x...x...x.",
            ),
            bassSpec = "0:36a,2:36,4:36,6:36,8:32a,10:32,12:34,14:34",
            synthSpec = "0:0C,4:5C,8:3C,12:4C",
            activeFx = listOf(MixerBus.SYNTH to FxType.CHORUS, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "108 BPM",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "dub_chill",
            name = "Dub Chill",
            mood = "Echo · Basse ronde · Zen",
            bpm = 90,
            swingPercent = 57,
            kitType = DrumKitType.LOFI,
            rootNote = 7,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.DEEP_HOUSE,
            synthPreset = SynthPreset.AMBIANCE,
            drumGrids = mapOf(
                0 to "X.....x...X.....",
                1 to "....X.......X...",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "......x.......x.",
            ),
            bassSpec = "0:43a,6:43,9:46,12:41s",
            synthSpec = "2:0C,10:4C",
            activeFx = listOf(MixerBus.SYNTH to FxType.DELAY, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "90 BPM",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "melodic_downtempo",
            name = "Downtempo",
            mood = "Aérien · Cinématique · Doux",
            bpm = 98,
            swingPercent = 55,
            kitType = DrumKitType.TR_808,
            rootNote = 2,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.PLUCK,
            synthPreset = SynthPreset.PAD,
            drumGrids = mapOf(
                0 to "X.......X..x....",
                1 to "....X.......X...",
                2 to "x.g.x.x.x.g.x.x.",
            ),
            bassSpec = "0:38,6:41,8:34,12:36s",
            synthSpec = "0:0C,4:2,8:5C,12:4",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "98 BPM",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "g_funk",
            name = "G-Funk",
            mood = "West Coast · Sifflet · Basse Moog",
            bpm = 94,
            swingPercent = 60,
            kitType = DrumKitType.TR_808,
            rootNote = 2,
            scale = MusicalScale.PENTATONIC_MINOR,
            bassPreset = BassPreset.FUNK,
            synthPreset = SynthPreset.G_FUNK_WHISTLE,
            drumGrids = mapOf(
                0 to "X.......X..x....",
                1 to "....X.......X...",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "..x...x...x...x.",
            ),
            bassSpec = "0:38a,4:38,6:41,10:38s,14:43",
            synthSpec = "0:0,3:2,6:4,8:5,12:4,14:2",
            activeFx = listOf(MixerBus.SYNTH to FxType.CHORUS, MixerBus.BASS to FxType.SIDECHAIN),
            accentTag = "94 BPM · L.A.",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "amapiano_pro",
            name = "Amapiano 64p",
            mood = "Log Drum · Rhodes · Percs afro",
            bpm = 114,
            swingPercent = 62,
            kitType = DrumKitType.AMAPIANO,
            rootNote = 7,
            scale = MusicalScale.DORIAN,
            bassPreset = BassPreset.LOG_DRUM,
            synthPreset = SynthPreset.RHODES,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "......x...x...x.",
                2 to "x.xx.xx.x.xx.xx.",
                4 to "..x...x...x...x.",
            ),
            bassSpec = "0:43a,4:43,6:46,8:43,10:48s,14:46",
            synthSpec = "0:0C,6:3C,12:4C",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "114 BPM · Soweto",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "drill_uk",
            name = "UK Drill",
            mood = "Glides 808 · Hats serrés · Sombre",
            bpm = 142,
            swingPercent = 53,
            kitType = DrumKitType.DRILL,
            rootNote = 4,
            scale = MusicalScale.HARMONIC_MINOR,
            bassPreset = BassPreset.DRILL_GLIDE,
            synthPreset = SynthPreset.BRASS,
            drumGrids = mapOf(
                0 to "X..x...x..X...x.",
                1 to "......X.......X.",
                2 to "x.xxx.xx.xxxx.xx",
                3 to "..x...x...x...x.",
            ),
            bassSpec = "0:40a,3:40s,6:47s,10:40,12:39s,14:45",
            synthSpec = "0:0,4:2,8:0,12:4",
            activeFx = listOf(MixerBus.BASS to FxType.DISTORTION, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "142 BPM · Brixton",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "phonk_drift",
            name = "Phonk Drift",
            mood = "Cowbells · 808 saturée · Memphis",
            bpm = 144,
            swingPercent = 52,
            kitType = DrumKitType.PHONK,
            rootNote = 9,
            scale = MusicalScale.PHRYGIAN,
            bassPreset = BassPreset.PHONK_DISTO,
            synthPreset = SynthPreset.LEAD,
            drumGrids = mapOf(
                0 to "X...x...X..x....",
                1 to "....X.......X...",
                2 to "x.xxx.x.x.xxx.xx",
                6 to "x.x.x.xx.x.x.xx.",
            ),
            bassSpec = "0:45a,4:45,8:46s,12:45a,14:48",
            synthSpec = "0:0,2:1,4:0,6:4,8:0,10:1,12:3,14:2",
            activeFx = listOf(MixerBus.BASS to FxType.DISTORTION, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "144 BPM · Drift",
            pack = StylePack.URBAN,
        ),
        StyleTemplate(
            id = "hardstyle_raw",
            name = "Hardstyle Raw",
            mood = "Donk Bass · 150 BPM · Supersaw",
            bpm = 150,
            swingPercent = 50,
            kitType = DrumKitType.TECHNO,
            rootNote = 2,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.DONK,
            synthPreset = SynthPreset.SUPERSAW,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X.......X...",
                2 to "..x...x...x...x.",
            ),
            bassSpec = "0:38a,2:38,4:38,6:38,8:38a,10:38,12:38,14:38",
            synthSpec = "0:0C,4:3C,8:4C,12:5C",
            activeFx = listOf(MixerBus.BASS to FxType.DISTORTION, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "150 BPM · Rave",
            pack = StylePack.CLUB,
        ),
        StyleTemplate(
            id = "synthwave_outrun",
            name = "Synthwave 80s",
            mood = "Outrun · Neon · Arpèges analogiques",
            bpm = 106,
            swingPercent = 50,
            kitType = DrumKitType.SYNTHWAVE,
            rootNote = 0,
            scale = MusicalScale.DORIAN,
            bassPreset = BassPreset.SYNTHWAVE_80S,
            synthPreset = SynthPreset.TRANCE_ARP,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "....X.......X...",
                2 to "..x...x...x...x.",
                3 to "x.x.x.x.x.x.x.x.",
            ),
            bassSpec = "0:36a,2:36,4:36,6:36,8:34a,10:34,12:34,14:34",
            synthSpec = "0:0C,4:3C,8:4C,12:2C",
            activeFx = listOf(MixerBus.SYNTH to FxType.CHORUS, MixerBus.SYNTH to FxType.DELAY),
            accentTag = "106 BPM · Retro",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "dnb_roller",
            name = "DnB Roller",
            mood = "174 BPM · Amen Break · Neuro Reese",
            bpm = 174,
            swingPercent = 50,
            kitType = DrumKitType.DNB,
            rootNote = 5,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.NEURO_REESE,
            synthPreset = SynthPreset.PAD,
            drumGrids = mapOf(
                0 to "X.........X.....",
                1 to "....X..g....X...",
                2 to "x.x.x.x.x.x.x.x.",
                3 to "......g.......x.",
            ),
            bassSpec = "0:41a,6:44s,10:41a,14:48s",
            synthSpec = "0:0C,8:4C",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "174 BPM · Bristol",
            pack = StylePack.CLUB,
        ),
        StyleTemplate(
            id = "reggaeton_dembow",
            name = "Reggaeton Dembow",
            mood = "Dembow · Timbales · Fiesta",
            bpm = 96,
            swingPercent = 54,
            kitType = DrumKitType.REGGAETON,
            rootNote = 9,
            scale = MusicalScale.MINOR,
            bassPreset = BassPreset.SUB_808,
            synthPreset = SynthPreset.PLUCK,
            drumGrids = mapOf(
                0 to "X...X...X...X...",
                1 to "...X..X....X..X.",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "..x...x...x...x.",
            ),
            bassSpec = "0:33a,3:33,6:36,8:33a,11:33,14:31",
            synthSpec = "0:0,3:3,6:4,8:0,11:2,14:4",
            activeFx = listOf(MixerBus.BASS to FxType.SIDECHAIN, MixerBus.SYNTH to FxType.CHORUS),
            accentTag = "96 BPM · Latino",
            pack = StylePack.SUN,
        ),
        StyleTemplate(
            id = "chaabi_electro",
            name = "Chaâbi Électro",
            mood = "Maqâm Bayati · Guembri · Bendir",
            bpm = 124,
            swingPercent = 59,
            kitType = DrumKitType.MOROCCAN,
            rootNote = 2,
            scale = MusicalScale.BAYATI,
            bassPreset = BassPreset.GNAWA_GUEMBRI,
            synthPreset = SynthPreset.FLUTE_ORIENTAL,
            drumGrids = mapOf(
                0 to "X.....X.X.....X.",
                1 to "..x.X.....x.X...",
                2 to "x.x.x.x.x.x.x.x.",
                4 to "x..x..x.x..x..x.",
            ),
            bassSpec = "0:38a,4:38,6:41,8:39,12:38,14:42",
            synthSpec = "0:0,2:1,4:2,6:3,8:4,10:3,12:2,14:0",
            activeFx = listOf(MixerBus.SYNTH to FxType.REVERB, MixerBus.DRUMS to FxType.COMPRESSOR),
            accentTag = "124 BPM · Maghreb",
            pack = StylePack.CHILL,
        ),
        StyleTemplate(
            id = "dub_sub_session",
            name = "Dub Session",
            mood = "Basse 40Hz · Orgue Chords · Delay",
            bpm = 88,
            swingPercent = 58,
            kitType = DrumKitType.LOFI,
            rootNote = 7,
            scale = MusicalScale.BLUES,
            bassPreset = BassPreset.DUB_SUB,
            synthPreset = SynthPreset.ORGAN_HOUSE,
            drumGrids = mapOf(
                0 to "X.....x...X.....",
                1 to "....X.......X...",
                2 to "x.x.x.x.x.x.x.x.",
                3 to "......x.......x.",
            ),
            bassSpec = "0:43a,6:43,9:46,12:41s",
            synthSpec = "2:0C,10:4C",
            activeFx = listOf(MixerBus.SYNTH to FxType.DELAY, MixerBus.SYNTH to FxType.REVERB),
            accentTag = "88 BPM · Kingston",
            pack = StylePack.CHILL,
        ),
    )

    fun findById(id: String): StyleTemplate? = allStyles.firstOrNull { it.id == id }

    fun filterByPack(pack: StylePack): List<StyleTemplate> =
        if (pack == StylePack.ALL) allStyles else allStyles.filter { it.pack == pack }

    /** Applique un style complet sur le projet actif (kit, BPM, swing, gamme, batterie, basse, synthé, FX). */
    fun applyStyle(project: ProjectState, style: StyleTemplate): ProjectState {
        val activePat = project.activePattern ?: return project
        val tracks = activePat.tracks.toMutableList()

        // Réinitialise les 6 premières pistes puis peint les grilles du style
        for (padIdx in 0 until minOf(6, tracks.size)) {
            val cleared = tracks[padIdx].steps.map { it.copy(active = false) }.toMutableList()
            val grid = style.drumGrids[padIdx]
            if (grid != null) {
                grid.take(MAX_STEPS).forEachIndexed { stepIdx, ch ->
                    val vel = when (ch) {
                        'X', '1' -> 0.96f
                        'x' -> 0.74f
                        'g' -> 0.45f
                        else -> 0f
                    }
                    if (vel > 0f) {
                        cleared[stepIdx] = cleared[stepIdx].copy(active = true, velocity = vel)
                    }
                }
            }
            tracks[padIdx] = tracks[padIdx].copy(lengthSteps = 16, steps = cleared)
        }
        val updatedPat = activePat.copy(lengthSteps = 16, tracks = tracks)

        // Basse
        val bassSteps = MutableList(MAX_STEPS) { BassStep(index = it) }
        MicroLlmComposer.parseCompactBass(style.bassSpec).forEach { act ->
            if (act is com.example.ai.AiAction.SetBassStep) {
                val (qMidi, qCents) = MusicTheory.quantizeMidiToScale(act.midiNote, style.rootNote, style.scale)
                bassSteps[act.stepIndex] = BassStep(
                    index = act.stepIndex,
                    active = true,
                    midiNote = qMidi,
                    centsOffset = qCents,
                    velocity = act.velocity,
                    accent = act.accent,
                    slide = act.slide,
                    gateSteps = act.gateSteps,
                )
            }
        }

        // Synthé
        val synthSteps = MutableList(MAX_STEPS) { SynthStep(index = it) }
        MicroLlmComposer.parseCompactSynth(style.synthSpec).forEach { act ->
            if (act is com.example.ai.AiAction.SetSynthStep) {
                synthSteps[act.stepIndex] = SynthStep(
                    index = act.stepIndex,
                    active = true,
                    chordDegree = act.chordDegree,
                    isChord = act.isChord,
                    velocity = act.velocity,
                    gateSteps = act.gateSteps,
                )
            }
        }

        // Rack FX (active uniquement les FX du style pour garder le son propre)
        val newRack = project.fxRack.mapValues { (bus, slots) ->
            val wanted = style.activeFx.filter { it.first == bus }.map { it.second }.toMutableList()
            val out = slots.map { slot ->
                val hit = wanted.firstOrNull { it == slot.type }
                if (hit != null) {
                    wanted.remove(hit)
                    slot.copy(bypass = false)
                } else {
                    slot.copy(bypass = true)
                }
            }.toMutableList()
            wanted.forEachIndexed { i, fxType ->
                if (out.isNotEmpty()) {
                    val replaceIdx = (out.lastIndex - i).coerceAtLeast(0)
                    out[replaceIdx] = FxSlot(
                        id = out[replaceIdx].id,
                        type = fxType,
                        bypass = false,
                        mix = if (fxType == FxType.SIDECHAIN || fxType == FxType.DJ_FILTER) 0.65f else 0.42f,
                        p1 = fxType.defaultP1,
                        p2 = fxType.defaultP2,
                    )
                }
            }
            out
        }

        return project.copy(
            bpm = style.bpm,
            swingPercent = style.swingPercent,
            kitType = style.kitType,
            pads = defaultPadsForKit(style.kitType),
            patterns = project.patterns.map { if (it.id == updatedPat.id) updatedPat else it },
            bassParams = style.bassPreset.params(style.rootNote, style.scale),
            bassPattern = project.bassPattern.copy(lengthSteps = 16, steps = bassSteps),
            synthParams = style.synthPreset.params(style.rootNote, style.scale),
            synthPattern = project.synthPattern.copy(lengthSteps = 16, steps = synthSteps),
            fxRack = newRack,
        )
    }

    /** Crée une variation rythmique & mélodique musicale à partir du projet courant. */
    fun createVariation(project: ProjectState, seed: Int = System.currentTimeMillis().toInt()): ProjectState {
        val rng = Random(seed)
        val activePat = project.activePattern ?: return project
        val tracks = activePat.tracks.toMutableList()

        // Ajoute quelques ghost notes ou variations de hi-hat sans détruire le kick principal
        if (tracks.size > 2) {
            val hat = tracks[2]
            val steps = hat.steps.toMutableList()
            for (i in 0 until hat.safeLength) {
                if (i % 2 == 1 && rng.nextFloat() < 0.45f) {
                    steps[i] = steps[i].copy(active = !steps[i].active, velocity = 0.50f + rng.nextFloat() * 0.35f)
                }
            }
            tracks[2] = hat.copy(steps = steps)
        }
        // Petit fill de caisse claire sur les 2 derniers pas
        if (tracks.size > 1) {
            val snare = tracks[1]
            val steps = snare.steps.toMutableList()
            val len = snare.safeLength
            if (len >= 4) {
                steps[len - 1] = steps[len - 1].copy(active = rng.nextBoolean(), velocity = 0.72f)
                steps[len - 2] = steps[len - 2].copy(active = rng.nextBoolean(), velocity = 0.58f)
            }
            tracks[1] = snare.copy(steps = steps)
        }

        // Légère variation mélodique sur les pas synthé actifs
        val synthSteps = project.synthPattern.steps.map { st ->
            if (st.active && rng.nextFloat() < 0.5f) {
                st.copy(chordDegree = rng.nextInt(0, 6))
            } else st
        }
        // Variation de note de basse quantifiée dans la gamme
        val bassSteps = project.bassPattern.steps.map { st ->
            if (st.active && st.index != 0 && rng.nextFloat() < 0.4f) {
                val delta = listOf(-2, 0, 2, 3, 5, 7)[rng.nextInt(6)]
                val (qMidi, qCents) = MusicTheory.quantizeMidiToScale(
                    (st.midiNote + delta).coerceIn(28, 56),
                    project.bassParams.rootNote,
                    project.bassParams.scale,
                )
                st.copy(midiNote = qMidi, centsOffset = qCents)
            } else st
        }

        val updatedPat = activePat.copy(tracks = tracks)
        return project.copy(
            patterns = project.patterns.map { if (it.id == updatedPat.id) updatedPat else it },
            bassPattern = project.bassPattern.copy(steps = bassSteps),
            synthPattern = project.synthPattern.copy(steps = synthSteps),
        )
    }
}
