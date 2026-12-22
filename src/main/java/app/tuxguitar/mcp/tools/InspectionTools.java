package app.tuxguitar.mcp.tools;

import app.tuxguitar.io.base.TGFileFormat;
import app.tuxguitar.io.base.TGFileFormatManager;
import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.player.base.MidiInstrument;
import app.tuxguitar.player.base.MidiPercussionKey;
import app.tuxguitar.player.base.MidiPlayer;
import app.tuxguitar.song.models.TGBeat;
import app.tuxguitar.song.models.TGChannel;
import app.tuxguitar.song.models.TGDivisionType;
import app.tuxguitar.song.models.TGDuration;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGMeasureHeader;
import app.tuxguitar.song.models.TGNote;
import app.tuxguitar.song.models.TGNoteEffect;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGString;
import app.tuxguitar.song.models.TGTempo;
import app.tuxguitar.song.models.TGTimeSignature;
import app.tuxguitar.song.models.TGTrack;
import app.tuxguitar.song.models.TGVoice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static app.tuxguitar.mcp.tools.TuxGuitarTools.*;

/**
 * Read-only inspection tools for querying the open TuxGuitar song, tracks, measures,
 * MIDI instruments, GM percussion keys, and available file formats.
 */
final class InspectionTools {

    private InspectionTools() {}

    static void register(ToolRegistry registry, TuxGuitarBridge bridge) {
        registry.register(getSongInfoTool(bridge));
        registry.register(listTracksTool(bridge));
        registry.register(getMeasureTool(bridge));
        registry.register(listPercussionKeysTool(bridge));
        registry.register(listInstrumentsTool(bridge));
        registry.register(listFileFormatsTool(bridge));
    }

    private static McpTool getSongInfoTool(TuxGuitarBridge bridge) {
        return tool(
                "get_song_info",
                "Get metadata, structure, channels, tempo/time signature overview, loop range, and playback state of the currently open song in TuxGuitar.",
                emptySchema(),
                args -> bridge.readLocked(() -> {
                    TGSong song = bridge.getSong();
                    if (song == null) {
                        throw new IllegalStateException("No song is open");
                    }
                    MidiPlayer player = bridge.getMidiPlayer();
                    MidiInstrument[] instruments = player.getInstruments();

                    List<Object> channels = new ArrayList<>();
                    for (int i = 0; i < song.countChannels(); i++) {
                        TGChannel ch = song.getChannel(i);
                        String programName = (!ch.isPercussionChannel() && instruments != null
                                && ch.getProgram() >= 0 && ch.getProgram() < instruments.length)
                                ? instruments[ch.getProgram()].getName()
                                : (ch.isPercussionChannel() ? "Percussion" : "Program " + ch.getProgram());
                        channels.add(Json.object(
                                "id", ch.getChannelId(),
                                "name", nonNull(ch.getName()),
                                "percussion", ch.isPercussionChannel(),
                                "bank", ch.getBank(),
                                "program", ch.getProgram(),
                                "instrument", programName,
                                "volume", ch.getVolume(),
                                "balance", ch.getBalance()
                        ));
                    }

                    List<Object> headers = new ArrayList<>();
                    int headerLimit = Math.min(song.countMeasureHeaders(), 128);
                    for (int i = 0; i < headerLimit; i++) {
                        TGMeasureHeader h = song.getMeasureHeader(i);
                        TGTimeSignature ts = h.getTimeSignature();
                        Map<String, Object> hm = Json.object(
                                "number", h.getNumber(),
                                "tempo_bpm", h.getTempo().getQuarterValue(),
                                "time_signature", ts.getNumerator() + "/" + ts.getDenominator().getValue(),
                                "repeat_open", h.isRepeatOpen(),
                                "repeat_close", h.getRepeatClose(),
                                "triplet_feel", tripletFeelName(h.getTripletFeel())
                        );
                        if (h.getRepeatAlternative() > 0) {
                            hm.put("repeat_alternative", h.getRepeatAlternative());
                        }
                        if (h.hasMarker() && h.getMarker() != null) {
                            hm.put("marker", nonNull(h.getMarker().getTitle()));
                        }
                        headers.add(hm);
                    }

                    TGMeasureHeader first = song.countMeasureHeaders() > 0 ? song.getMeasureHeader(0) : null;
                    return Json.object(
                            "name", nonNull(song.getName()),
                            "artist", nonNull(song.getArtist()),
                            "album", nonNull(song.getAlbum()),
                            "author", nonNull(song.getAuthor()),
                            "comments", nonNull(song.getComments()),
                            "track_count", song.countTracks(),
                            "measure_count", song.countMeasureHeaders(),
                            "initial_tempo_bpm", first != null ? first.getTempo().getQuarterValue() : 120,
                            "initial_time_signature", first != null
                                    ? first.getTimeSignature().getNumerator() + "/" + first.getTimeSignature().getDenominator().getValue()
                                    : "4/4",
                            "playing", player.isRunning(),
                            "metronome_enabled", player.isMetronomeEnabled(),
                            "loop_enabled", player.getMode().isLoop(),
                            "loop_start_measure", player.getMode().getLoopSHeader(),
                            "loop_end_measure", player.getMode().getLoopEHeader(),
                            "channels", channels,
                            "measures_overview", headers
                    );
                })
        );
    }

    private static McpTool listTracksTool(TuxGuitarBridge bridge) {
        return tool(
                "list_tracks",
                "List all tracks in the open TuxGuitar song, including track number (1-based), name, percussion flag, mute/solo, channel/instrument, and string tunings.",
                emptySchema(),
                args -> bridge.readLocked(() -> {
                    TGSong song = bridge.getSong();
                    if (song == null) {
                        throw new IllegalStateException("No song is open");
                    }
                    MidiInstrument[] instruments = bridge.getMidiPlayer().getInstruments();
                    List<Object> tracks = new ArrayList<>();
                    for (int i = 0; i < song.countTracks(); i++) {
                        TGTrack t = song.getTrack(i);
                        List<Object> strings = new ArrayList<>();
                        for (TGString s : t.getStrings()) {
                            strings.add(Json.object(
                                    "number", s.getNumber(),
                                    "midi", s.getValue(),
                                    "note", TuxGuitarBridge.midiToNoteName(s.getValue())
                            ));
                        }
                        TGChannel ch = bridge.findChannel(song, t.getChannelId());
                        int program = ch != null ? ch.getProgram() : 0;
                        String instName = (ch != null && !ch.isPercussionChannel()
                                && instruments != null && program >= 0 && program < instruments.length)
                                ? instruments[program].getName()
                                : (t.isPercussion() ? "Percussion" : "");
                        tracks.add(Json.object(
                                "number", t.getNumber(),
                                "name", nonNull(t.getName()),
                                "percussion", t.isPercussion(),
                                "channel_id", t.getChannelId(),
                                "channel_name", ch != null ? nonNull(ch.getName()) : "",
                                "program", program,
                                "instrument", instName,
                                "mute", t.isMute(),
                                "solo", t.isSolo(),
                                "offset", t.getOffset(),
                                "string_count", t.stringCount(),
                                "strings", strings
                        ));
                    }
                    return Json.object("tracks", tracks);
                })
        );
    }

    private static McpTool getMeasureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based start measure number"),
                        "end_measure", prop("integer", "Optional inclusive 1-based end measure number (defaults to measure)")
                ),
                Json.array("measure")
        );
        return tool(
                "get_measure",
                "Read all beats, voices, durations, chords, text, and notes (with effects) in one or more measures of a track. Beat positions are 1-based quarter-note offsets (e.g. 1.0, 1.5, 2.0).",
                schema,
                args -> bridge.readLocked(() -> {
                    TGSong song = bridge.getSong();
                    int trackNum = optInt(args, "track", 1);
                    int startMeasure = reqInt(args, "measure");
                    int endMeasure = optInt(args, "end_measure", startMeasure);
                    if (endMeasure < startMeasure) {
                        throw new IllegalArgumentException("end_measure must be >= measure");
                    }
                    if (endMeasure - startMeasure > 32) {
                        throw new IllegalArgumentException("Request at most 32 measures per call");
                    }

                    TGTrack track = bridge.requireTrack(song, trackNum);
                    List<Object> measuresOut = new ArrayList<>();
                    for (int mNum = startMeasure; mNum <= endMeasure; mNum++) {
                        TGMeasure measure = bridge.requireMeasure(track, mNum);
                        measuresOut.add(serializeMeasure(track, measure));
                    }
                    return Json.object(
                            "track", track.getNumber(),
                            "track_name", nonNull(track.getName()),
                            "percussion", track.isPercussion(),
                            "measures", measuresOut
                    );
                })
        );
    }

    private static McpTool listPercussionKeysTool(TuxGuitarBridge bridge) {
        return tool(
                "list_percussion_keys",
                "List General MIDI percussion key numbers (e.g. 36=Bass Drum, 38=Acoustic Snare, 42=Closed Hi-Hat) used as fret/value on percussion tracks.",
                emptySchema(),
                args -> {
                    MidiPercussionKey[] keys = bridge.getMidiPlayer().getPercussionKeys();
                    List<Object> out = new ArrayList<>();
                    if (keys != null) {
                        for (MidiPercussionKey key : keys) {
                            out.add(Json.object("midi", key.getValue(), "name", key.getName()));
                        }
                    }
                    return Json.object("percussion_keys", out);
                }
        );
    }

    private static McpTool listInstrumentsTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("filter", prop("string", "Optional case-insensitive substring filter (e.g. 'guitar', 'bass', 'piano')")),
                Collections.emptyList()
        );
        return tool(
                "list_instruments",
                "List General MIDI instrument program numbers (0..127) supported by TuxGuitar, optionally filtered by name.",
                schema,
                args -> {
                    String filter = optString(args, "filter", "").toLowerCase(Locale.ROOT).trim();
                    MidiInstrument[] instruments = bridge.getMidiPlayer().getInstruments();
                    List<Object> out = new ArrayList<>();
                    if (instruments != null) {
                        for (int i = 0; i < instruments.length; i++) {
                            String name = instruments[i].getName();
                            if (filter.isEmpty() || name.toLowerCase(Locale.ROOT).contains(filter)) {
                                out.add(Json.object("program", i, "name", name));
                            }
                        }
                    }
                    return Json.object("instruments", out);
                }
        );
    }

    private static McpTool listFileFormatsTool(TuxGuitarBridge bridge) {
        return tool(
                "list_file_formats",
                "List file formats TuxGuitar can currently read and write (e.g. tg, gp5, gp4, gp3, gpx, mid, xml).",
                emptySchema(),
                args -> {
                    TGFileFormatManager fm = TGFileFormatManager.getInstance(bridge.getContext());
                    List<Object> readers = new ArrayList<>();
                    for (TGFileFormat f : fm.findReadFileFormats(null)) {
                        readers.add(Json.object("name", f.getName(), "extensions", Arrays.asList(f.getSupportedFormats())));
                    }
                    List<Object> writers = new ArrayList<>();
                    for (TGFileFormat f : fm.findWriteFileFormats(null)) {
                        writers.add(Json.object("name", f.getName(), "extensions", Arrays.asList(f.getSupportedFormats())));
                    }
                    return Json.object("read_formats", readers, "write_formats", writers);
                }
        );
    }

    static Map<String, Object> serializeMeasure(TGTrack track, TGMeasure measure) {
        TGMeasureHeader header = measure.getHeader();
        TGTimeSignature ts = header.getTimeSignature();
        TGTempo tempo = header.getTempo();

        List<Object> beatsOut = new ArrayList<>();
        for (int b = 0; b < measure.countBeats(); b++) {
            TGBeat beat = measure.getBeat(b);
            double beatPos = TuxGuitarBridge.absoluteTickToBeat(measure, beat.getStart());

            List<Object> voicesOut = new ArrayList<>();
            for (int v = 0; v < beat.countVoices(); v++) {
                TGVoice voice = beat.getVoice(v);
                if (voice == null || voice.isEmpty()) {
                    continue;
                }
                TGDuration dur = voice.getDuration();
                TGDivisionType div = dur.getDivision();

                List<Object> notesOut = new ArrayList<>();
                for (int n = 0; n < voice.countNotes(); n++) {
                    TGNote note = voice.getNote(n);
                    Map<String, Object> nm = Json.object(
                            "string", note.getString(),
                            "fret", note.getValue(),
                            "velocity", note.getVelocity(),
                            "tied", note.isTiedNote()
                    );
                    if (!track.isPercussion()) {
                        TGString s = track.getString(note.getString());
                        if (s != null) {
                            int midi = s.getValue() + note.getValue();
                            nm.put("midi", midi);
                            nm.put("pitch", TuxGuitarBridge.midiToNoteName(midi));
                        }
                    }
                    List<String> effects = describeEffects(note.getEffect());
                    if (!effects.isEmpty()) {
                        nm.put("effects", effects);
                    }
                    notesOut.add(nm);
                }

                Map<String, Object> vm = Json.object(
                        "voice", v,
                        "rest", voice.isRestVoice(),
                        "duration", dur.getValue(),
                        "dotted", dur.isDotted(),
                        "double_dotted", dur.isDoubleDotted(),
                        "notes", notesOut
                );
                if (div != null && (div.getEnters() != 1 || div.getTimes() != 1)) {
                    vm.put("tuplet", div.getEnters() + ":" + div.getTimes());
                }
                voicesOut.add(vm);
            }

            Map<String, Object> bm = Json.object(
                    "beat", beatPos,
                    "tick_offset", beat.getStart() - measure.getStart(),
                    "voices", voicesOut
            );
            if (beat.isChordBeat() && beat.getChord() != null) {
                bm.put("chord", nonNull(beat.getChord().getName()));
            }
            if (beat.isTextBeat() && beat.getText() != null) {
                bm.put("text", nonNull(beat.getText().getValue()));
            }
            beatsOut.add(bm);
        }

        Map<String, Object> m = Json.object(
                "number", measure.getNumber(),
                "tempo_bpm", tempo.getQuarterValue(),
                "time_signature", ts.getNumerator() + "/" + ts.getDenominator().getValue(),
                "key_signature", measure.getKeySignature(),
                "repeat_open", header.isRepeatOpen(),
                "repeat_close", header.getRepeatClose(),
                "triplet_feel", tripletFeelName(header.getTripletFeel()),
                "beats", beatsOut
        );
        if (header.hasMarker() && header.getMarker() != null) {
            m.put("marker", nonNull(header.getMarker().getTitle()));
        }
        return m;
    }

    private static List<String> describeEffects(TGNoteEffect fx) {
        if (fx == null || !fx.hasAnyEffect()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>();
        if (fx.isHammer()) list.add("hammer_on");
        if (fx.isSlide()) list.add("slide");
        if (fx.isBend()) list.add("bend");
        if (fx.isVibrato()) list.add("vibrato");
        if (fx.isPalmMute()) list.add("palm_mute");
        if (fx.isDeadNote()) list.add("dead_note");
        if (fx.isGhostNote()) list.add("ghost_note");
        if (fx.isAccentuatedNote()) list.add("accent");
        if (fx.isHeavyAccentuatedNote()) list.add("heavy_accent");
        if (fx.isLetRing()) list.add("let_ring");
        if (fx.isStaccato()) list.add("staccato");
        if (fx.isHarmonic()) list.add("harmonic");
        if (fx.isGrace()) list.add("grace");
        if (fx.isTapping()) list.add("tapping");
        if (fx.isSlapping()) list.add("slapping");
        if (fx.isPopping()) list.add("popping");
        if (fx.isTremoloPicking()) list.add("tremolo_picking");
        if (fx.isTremoloBar()) list.add("tremolo_bar");
        if (fx.isTrill()) list.add("trill");
        if (fx.isFadeIn()) list.add("fade_in");
        return list;
    }

    static String tripletFeelName(int feel) {
        switch (feel) {
            case TGMeasureHeader.TRIPLET_FEEL_EIGHTH:    return "eighth";
            case TGMeasureHeader.TRIPLET_FEEL_SIXTEENTH: return "sixteenth";
            default:                                     return "none";
        }
    }
}
