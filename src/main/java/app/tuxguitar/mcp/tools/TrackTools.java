package app.tuxguitar.mcp.tools;

import app.tuxguitar.action.TGActionContext;
import app.tuxguitar.document.TGDocumentContextAttributes;
import app.tuxguitar.editor.action.channel.TGAddNewChannelAction;
import app.tuxguitar.editor.action.channel.TGUpdateChannelAction;
import app.tuxguitar.editor.action.track.TGAddNewTrackAction;
import app.tuxguitar.editor.action.track.TGChangeTrackTuningAction;
import app.tuxguitar.editor.action.track.TGRemoveTrackAction;
import app.tuxguitar.editor.action.track.TGSetTrackChannelAction;
import app.tuxguitar.editor.action.track.TGSetTrackMuteAction;
import app.tuxguitar.editor.action.track.TGSetTrackNameAction;
import app.tuxguitar.editor.action.track.TGSetTrackSoloAction;
import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.song.managers.TGSongManager;
import app.tuxguitar.song.models.TGChannel;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGString;
import app.tuxguitar.song.models.TGTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static app.tuxguitar.mcp.tools.TuxGuitarTools.*;

/**
 * Track management tools: add/update/remove tracks, configure string tunings & capo offset,
 * and assign General MIDI instruments/volumes/panning.
 */
final class TrackTools {

    private TrackTools() {}

    static void register(ToolRegistry registry, TuxGuitarBridge bridge) {
        registry.register(addTrackTool(bridge));
        registry.register(updateTrackTool(bridge));
        registry.register(removeTrackTool(bridge));
        registry.register(setTrackTuningTool(bridge));
        registry.register(setTrackInstrumentTool(bridge));
    }

    private static McpTool addTrackTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "name", prop("string", "Optional track name (e.g. 'Drums', 'Lead Guitar', 'Bass')"),
                        "percussion", prop("boolean", "If true, configure track as a General MIDI percussion/drum track (default false)")
                ),
                Collections.emptyList()
        );
        return tool(
                "add_track",
                "Add a new instrument or percussion (drum) track to the song.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    if (song == null) {
                        throw new IllegalStateException("No song is open");
                    }
                    String name = optString(args, "name", null);
                    boolean percussion = optBool(args, "percussion", false);

                    TGActionContext addCtx = bridge.executeAction(TGAddNewTrackAction.NAME, ctx ->
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song));
                    TGTrack newTrack = addCtx.getAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK);
                    if (newTrack == null) {
                        newTrack = bridge.getSongManager().getLastTrack(song);
                    }
                    final TGTrack track = newTrack;

                    if (percussion) {
                        TGSongManager sm = bridge.getSongManager();
                        TGChannel percChannel = null;
                        for (int i = 0; i < song.countChannels(); i++) {
                            if (song.getChannel(i).isPercussionChannel()) {
                                percChannel = song.getChannel(i);
                                break;
                            }
                        }
                        if (percChannel == null) {
                            percChannel = sm.addPercussionChannel(song);
                        }
                        final TGChannel targetChannel = percChannel;
                        bridge.executeAction(TGSetTrackChannelAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_CHANNEL, targetChannel);
                        });
                    }

                    if (name != null && !name.isEmpty()) {
                        bridge.executeAction(TGSetTrackNameAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGSetTrackNameAction.ATTRIBUTE_TRACK_NAME, name);
                        });
                    }

                    return Json.object(
                            "ok", true,
                            "track", track.getNumber(),
                            "name", nonNull(track.getName()),
                            "percussion", track.isPercussion(),
                            "channel_id", track.getChannelId()
                    );
                }
        );
    }

    private static McpTool updateTrackTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number"),
                        "name", prop("string", "New track name"),
                        "mute", prop("boolean", "Set mute state"),
                        "solo", prop("boolean", "Set solo state")
                ),
                Json.array("track")
        );
        return tool(
                "update_track",
                "Update track name, mute, and/or solo state.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, reqInt(args, "track"));

                    if (args.containsKey("name") && args.get("name") != null) {
                        String newName = String.valueOf(args.get("name"));
                        bridge.executeAction(TGSetTrackNameAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGSetTrackNameAction.ATTRIBUTE_TRACK_NAME, newName);
                        });
                    }
                    if (args.containsKey("mute") && args.get("mute") != null) {
                        boolean mute = optBool(args, "mute", false);
                        bridge.executeAction(TGSetTrackMuteAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGSetTrackMuteAction.ATTRIBUTE_MUTE, mute);
                        });
                    }
                    if (args.containsKey("solo") && args.get("solo") != null) {
                        boolean solo = optBool(args, "solo", false);
                        bridge.executeAction(TGSetTrackSoloAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGSetTrackSoloAction.ATTRIBUTE_SOLO, solo);
                        });
                    }
                    return Json.object(
                            "ok", true,
                            "track", track.getNumber(),
                            "name", nonNull(track.getName()),
                            "mute", track.isMute(),
                            "solo", track.isSolo()
                    );
                }
        );
    }

    private static McpTool removeTrackTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("track", prop("integer", "1-based track number to remove")),
                Json.array("track")
        );
        return tool(
                "remove_track",
                "Remove a track by 1-based track number (cannot remove the last remaining track).",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    if (song == null || song.countTracks() <= 1) {
                        throw new IllegalStateException("Cannot remove the only remaining track");
                    }
                    TGTrack track = bridge.requireTrack(song, reqInt(args, "track"));
                    bridge.executeAction(TGRemoveTrackAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                    });
                    return Json.object("ok", true, "track_count", song.countTracks());
                }
        );
    }

    private static McpTool setTrackTuningTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "preset", propEnum("string", "Optional tuning preset instead of custom strings",
                                Json.array("standard_guitar", "drop_d", "eb_standard", "d_standard", "dadgad", "open_g", "standard_bass_4", "drop_d_bass_4", "standard_bass_5")),
                        "strings", Json.object(
                                "type", "array",
                                "description", "Custom string pitches from string 1 (highest) to lowest, as MIDI integers (e.g. [64,59,55,50,45,38]) or note names (e.g. ['E4','B3','G3','D3','A2','D2'])",
                                "items", Json.object("type", "string")
                        ),
                        "offset", prop("integer", "Capo/semitone offset (-24..24, default unchanged)")
                ),
                Collections.emptyList()
        );
        return tool(
                "set_track_tuning",
                "Change string count/tuning (e.g. Drop D, 4-string bass, DADGAD, or custom MIDI/note pitches) and/or capo offset on a pitched track.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    if (track.isPercussion()) {
                        throw new IllegalArgumentException("Cannot change tuning on a percussion track");
                    }

                    int[] midiValues;
                    String preset = optString(args, "preset", null);
                    if (preset != null && !preset.isEmpty()) {
                        midiValues = presetTuning(preset);
                    } else if (args.get("strings") instanceof List<?>) {
                        List<?> raw = (List<?>) args.get("strings");
                        if (raw.isEmpty() || raw.size() > TGTrack.MAX_STRINGS) {
                            throw new IllegalArgumentException("strings must contain 1.." + TGTrack.MAX_STRINGS + " entries");
                        }
                        midiValues = new int[raw.size()];
                        for (int i = 0; i < raw.size(); i++) {
                            midiValues[i] = parseMidiOrNote(raw.get(i));
                        }
                    } else {
                        midiValues = new int[track.stringCount()];
                        for (int i = 0; i < track.stringCount(); i++) {
                            midiValues[i] = track.getStrings().get(i).getValue();
                        }
                    }

                    int offset = args.containsKey("offset") && args.get("offset") != null
                            ? clamp(reqInt(args, "offset"), TGTrack.MIN_OFFSET, TGTrack.MAX_OFFSET)
                            : track.getOffset();

                    List<TGString> newStrings = new ArrayList<>(midiValues.length);
                    for (int i = 0; i < midiValues.length; i++) {
                        newStrings.add(TGSongManager.newString(bridge.getFactory(), i + 1, midiValues[i]));
                    }

                    bridge.executeAction(TGChangeTrackTuningAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                        ctx.setAttribute(TGChangeTrackTuningAction.ATTRIBUTE_STRINGS, newStrings);
                        ctx.setAttribute(TGChangeTrackTuningAction.ATTRIBUTE_OFFSET, offset);
                    });

                    List<Object> outStrings = new ArrayList<>();
                    for (TGString s : track.getStrings()) {
                        outStrings.add(Json.object(
                                "number", s.getNumber(),
                                "midi", s.getValue(),
                                "note", TuxGuitarBridge.midiToNoteName(s.getValue())
                        ));
                    }
                    return Json.object("ok", true, "track", track.getNumber(), "offset", track.getOffset(), "strings", outStrings);
                }
        );
    }

    private static McpTool setTrackInstrumentTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number"),
                        "program", prop("integer", "General MIDI program number 0..127 (use list_instruments to browse, e.g. 25=Acoustic Guitar, 29=Overdriven Guitar, 30=Distortion Guitar, 33=Electric Bass Finger)"),
                        "volume", prop("integer", "Channel volume 0..127"),
                        "balance", prop("integer", "Stereo pan 0..127 (64=center)"),
                        "channel_name", prop("string", "Optional channel label")
                ),
                Json.array("track")
        );
        return tool(
                "set_track_instrument",
                "Set a track's General MIDI instrument (program), volume, and/or stereo balance. Automatically creates a dedicated channel if the track currently shares one.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, reqInt(args, "track"));
                    if (track.isPercussion() && args.containsKey("program") && args.get("program") != null) {
                        throw new IllegalArgumentException("Percussion tracks use the GM Drum Kit; omit 'program' to adjust volume/balance only");
                    }

                    TGChannel current = bridge.findChannel(song, track.getChannelId());
                    // If multiple tracks share this channel, allocate a dedicated channel so we don't mutate another track
                    int sharedCount = 0;
                    for (int i = 0; i < song.countTracks(); i++) {
                        if (song.getTrack(i).getChannelId() == track.getChannelId()) {
                            sharedCount++;
                        }
                    }
                    TGChannel targetChannel = current;
                    if (targetChannel == null || (sharedCount > 1 && !track.isPercussion())) {
                        TGActionContext addChCtx = bridge.executeAction(TGAddNewChannelAction.NAME, ctx ->
                                ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song));
                        TGChannel created = addChCtx.getAttribute(TGDocumentContextAttributes.ATTRIBUTE_CHANNEL);
                        if (created == null) {
                            created = song.getChannel(song.countChannels() - 1);
                        }
                        targetChannel = created;
                        final TGChannel assigned = targetChannel;
                        bridge.executeAction(TGSetTrackChannelAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_CHANNEL, assigned);
                        });
                    }

                    final TGChannel ch = targetChannel;
                    short program = args.containsKey("program") && args.get("program") != null
                            ? (short) clamp(reqInt(args, "program"), 0, 127)
                            : ch.getProgram();
                    short volume = args.containsKey("volume") && args.get("volume") != null
                            ? (short) clamp(reqInt(args, "volume"), 0, 127)
                            : ch.getVolume();
                    short balance = args.containsKey("balance") && args.get("balance") != null
                            ? (short) clamp(reqInt(args, "balance"), 0, 127)
                            : ch.getBalance();
                    String chName = optString(args, "channel_name", nonNull(ch.getName()));

                    bridge.executeAction(TGUpdateChannelAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_CHANNEL, ch);
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_BANK, ch.getBank());
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_PROGRAM, program);
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_VOLUME, volume);
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_BALANCE, balance);
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_CHORUS, ch.getChorus());
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_REVERB, ch.getReverb());
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_PHASER, ch.getPhaser());
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_TREMOLO, ch.getTremolo());
                        ctx.setAttribute(TGUpdateChannelAction.ATTRIBUTE_NAME, chName);
                    });

                    return Json.object(
                            "ok", true,
                            "track", track.getNumber(),
                            "channel_id", ch.getChannelId(),
                            "program", ch.getProgram(),
                            "volume", ch.getVolume(),
                            "balance", ch.getBalance()
                    );
                }
        );
    }

    static int[] presetTuning(String preset) {
        switch (preset) {
            case "standard_guitar": return new int[]{64, 59, 55, 50, 45, 40}; // E4 B3 G3 D3 A2 E2
            case "drop_d":          return new int[]{64, 59, 55, 50, 45, 38}; // E4 B3 G3 D3 A2 D2
            case "eb_standard":     return new int[]{63, 58, 54, 49, 44, 39};
            case "d_standard":      return new int[]{62, 57, 53, 48, 43, 38};
            case "dadgad":          return new int[]{62, 57, 55, 50, 45, 38};
            case "open_g":          return new int[]{62, 59, 55, 50, 43, 38};
            case "standard_bass_4": return new int[]{43, 38, 33, 28};         // G2 D2 A1 E1
            case "drop_d_bass_4":   return new int[]{43, 38, 33, 26};
            case "standard_bass_5": return new int[]{43, 38, 33, 28, 23};     // G2 D2 A1 E1 B0
            default:
                throw new IllegalArgumentException("Unknown tuning preset: " + preset);
        }
    }

    static int parseMidiOrNote(Object raw) {
        if (raw instanceof Number) {
            int val = ((Number) raw).intValue();
            if (val < 0 || val > 127) {
                throw new IllegalArgumentException("MIDI pitch out of range: " + val);
            }
            return val;
        }
        String s = String.valueOf(raw).trim();
        try {
            int val = Integer.parseInt(s);
            if (val >= 0 && val <= 127) {
                return val;
            }
        } catch (NumberFormatException ignored) {
        }
        String upper = s.toUpperCase(Locale.ROOT);
        if (upper.length() < 2) {
            throw new IllegalArgumentException("Invalid note name: " + s);
        }
        int base;
        switch (upper.charAt(0)) {
            case 'C': base = 0; break;
            case 'D': base = 2; break;
            case 'E': base = 4; break;
            case 'F': base = 5; break;
            case 'G': base = 7; break;
            case 'A': base = 9; break;
            case 'B': base = 11; break;
            default: throw new IllegalArgumentException("Invalid note name: " + s);
        }
        int idx = 1;
        if (idx < upper.length() && (upper.charAt(idx) == '#' || upper.charAt(idx) == 'B')) {
            base += (upper.charAt(idx) == '#') ? 1 : -1;
            idx++;
        }
        int octave = Integer.parseInt(upper.substring(idx));
        int midi = (octave + 1) * 12 + base;
        if (midi < 0 || midi > 127) {
            throw new IllegalArgumentException("Note out of MIDI range: " + s);
        }
        return midi;
    }
}
