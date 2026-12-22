package app.tuxguitar.mcp.tools;

import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MusicHelpersTest {

    @Test
    void convertsMidiToNoteNames() {
        assertEquals("C4", TuxGuitarBridge.midiToNoteName(60));
        assertEquals("E2", TuxGuitarBridge.midiToNoteName(40));
        assertEquals("E4", TuxGuitarBridge.midiToNoteName(64));
        assertEquals("A#2", TuxGuitarBridge.midiToNoteName(46));
    }

    @Test
    void parsesNoteNamesAndMidiNumbers() {
        assertEquals(64, TrackTools.parseMidiOrNote("E4"));
        assertEquals(38, TrackTools.parseMidiOrNote("D2"));
        assertEquals(46, TrackTools.parseMidiOrNote("Bb2"));
        assertEquals(46, TrackTools.parseMidiOrNote("A#2"));
        assertEquals(40, TrackTools.parseMidiOrNote(40));
        assertEquals(40, TrackTools.parseMidiOrNote("40"));
        assertThrows(IllegalArgumentException.class, () -> TrackTools.parseMidiOrNote("Z9"));
    }

    @Test
    void resolvesTuningPresets() {
        assertArrayEquals(new int[]{64, 59, 55, 50, 45, 38}, TrackTools.presetTuning("drop_d"));
        assertArrayEquals(new int[]{43, 38, 33, 28}, TrackTools.presetTuning("standard_bass_4"));
        assertThrows(IllegalArgumentException.class, () -> TrackTools.presetTuning("nonexistent"));
    }

    @Test
    void parsesTupletRatios() {
        assertArrayEquals(new int[]{1, 1}, NoteTools.parseTuplet(null));
        assertArrayEquals(new int[]{3, 2}, NoteTools.parseTuplet("3:2"));
        assertArrayEquals(new int[]{5, 4}, NoteTools.parseTuplet("5:4"));
        assertThrows(IllegalArgumentException.class, () -> NoteTools.parseTuplet("invalid"));
    }
}
