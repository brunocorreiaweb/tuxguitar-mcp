package app.tuxguitar.mcp.tools;

import app.tuxguitar.app.action.impl.marker.TGRemoveMarkerAction;
import app.tuxguitar.app.action.impl.marker.TGUpdateMarkerAction;
import app.tuxguitar.document.TGDocumentContextAttributes;
import app.tuxguitar.editor.action.composition.TGChangeInfoAction;
import app.tuxguitar.editor.action.composition.TGChangeKeySignatureAction;
import app.tuxguitar.editor.action.composition.TGChangeTempoRangeAction;
import app.tuxguitar.editor.action.composition.TGChangeTimeSignatureAction;
import app.tuxguitar.editor.action.composition.TGChangeTripletFeelAction;
import app.tuxguitar.editor.action.composition.TGRepeatAlternativeAction;
import app.tuxguitar.editor.action.composition.TGRepeatCloseAction;
import app.tuxguitar.editor.action.composition.TGRepeatOpenAction;
import app.tuxguitar.editor.action.file.TGNewSongAction;
import app.tuxguitar.editor.action.measure.TGAddMeasureAction;
import app.tuxguitar.editor.action.measure.TGCleanMeasureAction;
import app.tuxguitar.editor.action.measure.TGCopyMeasureFromAction;
import app.tuxguitar.editor.action.measure.TGRemoveMeasureAction;
import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.song.models.TGBeat;
import app.tuxguitar.song.models.TGColor;
import app.tuxguitar.song.models.TGDuration;
import app.tuxguitar.song.models.TGMarker;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGMeasureHeader;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGTimeSignature;
import app.tuxguitar.song.models.TGTrack;

import java.util.Collections;
import java.util.Map;

import static app.tuxguitar.mcp.tools.TuxGuitarTools.*;

/**
 * Song-level and measure-level composition tools: metadata, tempo, time/key signatures,
 * triplet feel, measure add/remove/clean/copy, repeats, and section markers.
 */
final class CompositionTools {

    private CompositionTools() {}

    static void register(ToolRegistry registry, TuxGuitarBridge bridge) {
        registry.register(newSongTool(bridge));
        registry.register(setSongInfoTool(bridge));
        registry.register(setTempoTool(bridge));
        registry.register(setTimeSignatureTool(bridge));
        registry.register(setKeySignatureTool(bridge));
        registry.register(setTripletFeelTool(bridge));
        registry.register(addMeasuresTool(bridge));
        registry.register(removeMeasureTool(bridge));
        registry.register(cleanMeasureTool(bridge));
        registry.register(copyMeasureTool(bridge));
        registry.register(setRepeatTool(bridge));
        registry.register(setMarkerTool(bridge));
        registry.register(removeMarkerTool(bridge));
    }

    private static McpTool newSongTool(TuxGuitarBridge bridge) {
        return tool(
                "new_song",
                "Create a new blank default song in TuxGuitar (replaces the current tab).",
                emptySchema(),
                args -> {
                    bridge.executeAction(TGNewSongAction.NAME);
                    return Json.object("ok", true, "message", "Created new default song");
                }
        );
    }

    private static McpTool setSongInfoTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "name", prop("string", "Song title"),
                        "artist", prop("string", "Artist name"),
                        "album", prop("string", "Album title"),
                        "author", prop("string", "Composer/author"),
                        "comments", prop("string", "Song comments/notes")
                ),
                Collections.emptyList()
        );
        return tool(
                "set_song_info",
                "Update song metadata (title, artist, album, author, comments) with undo support.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    if (song == null) {
                        throw new IllegalStateException("No song is open");
                    }
                    bridge.executeAction(TGChangeInfoAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_NAME, optString(args, "name", nonNull(song.getName())));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_ARTIST, optString(args, "artist", nonNull(song.getArtist())));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_ALBUM, optString(args, "album", nonNull(song.getAlbum())));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_AUTHOR, optString(args, "author", nonNull(song.getAuthor())));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_DATE, nonNull(song.getDate()));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_COPYRIGHT, nonNull(song.getCopyright()));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_WRITER, nonNull(song.getWriter()));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_TRANSCRIBER, nonNull(song.getTranscriber()));
                        ctx.setAttribute(TGChangeInfoAction.ATTRIBUTE_COMMENTS, optString(args, "comments", nonNull(song.getComments())));
                    });
                    return Json.object("ok", true, "name", nonNull(song.getName()), "artist", nonNull(song.getArtist()));
                }
        );
    }

    private static McpTool setTempoTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "bpm", prop("integer", "Tempo in BPM (1..320)"),
                        "measure", prop("integer", "1-based measure number to apply from (default 1)"),
                        "scope", propEnum("string", "Scope: 'all' (whole song), 'to_end' (from measure to end), or 'measure' (until next tempo change). Default 'all'.",
                                Json.array("all", "to_end", "measure"))
                ),
                Json.array("bpm")
        );
        return tool(
                "set_tempo",
                "Set the song or measure tempo in BPM (1..320) with native undo support.",
                schema,
                args -> {
                    int bpm = reqInt(args, "bpm");
                    if (bpm < TGChangeTempoRangeAction.MIN_TEMPO || bpm > TGChangeTempoRangeAction.MAX_TEMPO) {
                        throw new IllegalArgumentException("bpm must be between 1 and 320");
                    }
                    int measureNum = optInt(args, "measure", 1);
                    String scope = optString(args, "scope", "all");
                    int applyTo;
                    switch (scope) {
                        case "all":     applyTo = TGChangeTempoRangeAction.APPLY_TO_ALL; break;
                        case "to_end":  applyTo = TGChangeTempoRangeAction.APPLY_TO_END; break;
                        case "measure": applyTo = TGChangeTempoRangeAction.APPLY_TO_NEXT; break;
                        default:
                            throw new IllegalArgumentException("Invalid scope: " + scope);
                    }

                    TGSong song = bridge.getSong();
                    TGMeasureHeader header = bridge.requireHeader(song, measureNum);
                    bridge.executeAction(TGChangeTempoRangeAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                        ctx.setAttribute(TGChangeTempoRangeAction.ATTRIBUTE_TEMPO, bpm);
                        ctx.setAttribute(TGChangeTempoRangeAction.ATTRIBUTE_TEMPO_BASE, TGDuration.QUARTER);
                        ctx.setAttribute(TGChangeTempoRangeAction.ATTRIBUTE_TEMPO_BASE_DOTTED, Boolean.FALSE);
                        ctx.setAttribute(TGChangeTempoRangeAction.ATTRIBUTE_APPLY_TO, applyTo);
                    });
                    return Json.object("ok", true, "bpm", bpm, "measure", measureNum, "scope", scope);
                }
        );
    }

    private static McpTool setTimeSignatureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "numerator", prop("integer", "Beats per measure (e.g. 4, 3, 6, 7)"),
                        "denominator", prop("integer", "Beat unit (1, 2, 4, 8, 16, 32)"),
                        "measure", prop("integer", "1-based measure number (default 1)"),
                        "apply_to_end", prop("boolean", "Apply to all following measures (default true)")
                ),
                Json.array("numerator", "denominator")
        );
        return tool(
                "set_time_signature",
                "Change the time signature starting at a measure (e.g. 4/4, 3/4, 6/8, 7/8).",
                schema,
                args -> {
                    int numerator = reqInt(args, "numerator");
                    int denominator = reqInt(args, "denominator");
                    if (numerator < 1 || numerator > 32) {
                        throw new IllegalArgumentException("numerator must be between 1 and 32");
                    }
                    int measureNum = optInt(args, "measure", 1);
                    boolean applyToEnd = optBool(args, "apply_to_end", true);

                    TGSong song = bridge.getSong();
                    TGMeasureHeader header = bridge.requireHeader(song, measureNum);
                    TGTimeSignature ts = bridge.getFactory().newTimeSignature();
                    ts.setNumerator(numerator);
                    ts.setDenominator(bridge.createDuration(denominator, false, false, 1, 1));

                    bridge.executeAction(TGChangeTimeSignatureAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TIME_SIGNATURE, ts);
                        ctx.setAttribute(TGChangeTimeSignatureAction.ATTRIBUTE_APPLY_TO_END, applyToEnd);
                    });
                    return Json.object(
                            "ok", true,
                            "time_signature", numerator + "/" + denominator,
                            "measure", measureNum,
                            "apply_to_end", applyToEnd
                    );
                }
        );
    }

    private static McpTool setKeySignatureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number (default 1)"),
                        "key_signature", prop("integer", "TuxGuitar key signature code: 0=C/Am, 1..7=sharps (G,D,A,E,B,F#,C#), 8..14=flats (F,Bb,Eb,Ab,Db,Gb,Cb)"),
                        "apply_to_end", prop("boolean", "Apply to all following measures (default true)")
                ),
                Json.array("key_signature")
        );
        return tool(
                "set_key_signature",
                "Set the key signature on a track starting at a measure (0=C, 1..7=1..7 sharps, 8..14=1..7 flats).",
                schema,
                args -> {
                    int keySig = reqInt(args, "key_signature");
                    if (keySig < 0 || keySig > 14) {
                        throw new IllegalArgumentException("key_signature must be 0..14");
                    }
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, optInt(args, "measure", 1));
                    boolean applyToEnd = optBool(args, "apply_to_end", true);

                    bridge.executeAction(TGChangeKeySignatureAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGChangeKeySignatureAction.ATTRIBUTE_KEY_SIGNATURE, keySig);
                        ctx.setAttribute(TGChangeKeySignatureAction.ATTRIBUTE_APPLY_TO_END, applyToEnd);
                        ctx.setAttribute(TGChangeKeySignatureAction.ATTRIBUTE_APPLY_TO_SELECTION, Boolean.FALSE);
                    });
                    return Json.object("ok", true, "track", track.getNumber(), "measure", measure.getNumber(), "key_signature", keySig);
                }
        );
    }

    private static McpTool setTripletFeelTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "feel", propEnum("string", "Swing/triplet feel: 'none', 'eighth', or 'sixteenth'",
                                Json.array("none", "eighth", "sixteenth")),
                        "measure", prop("integer", "1-based measure number (default 1)"),
                        "apply_to_end", prop("boolean", "Apply to all following measures (default true)")
                ),
                Json.array("feel")
        );
        return tool(
                "set_triplet_feel",
                "Set swing / triplet feel ('none', 'eighth', or 'sixteenth') starting at a measure.",
                schema,
                args -> {
                    String feelStr = reqString(args, "feel");
                    int feel;
                    switch (feelStr) {
                        case "none":      feel = TGMeasureHeader.TRIPLET_FEEL_NONE; break;
                        case "eighth":    feel = TGMeasureHeader.TRIPLET_FEEL_EIGHTH; break;
                        case "sixteenth": feel = TGMeasureHeader.TRIPLET_FEEL_SIXTEENTH; break;
                        default:
                            throw new IllegalArgumentException("Invalid feel: " + feelStr);
                    }
                    TGSong song = bridge.getSong();
                    int measureNum = optInt(args, "measure", 1);
                    TGMeasureHeader header = bridge.requireHeader(song, measureNum);
                    boolean applyToEnd = optBool(args, "apply_to_end", true);

                    bridge.executeAction(TGChangeTripletFeelAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                        ctx.setAttribute(TGChangeTripletFeelAction.ATTRIBUTE_TRIPLET_FEEL, feel);
                        ctx.setAttribute(TGChangeTripletFeelAction.ATTRIBUTE_APPLY_TO_END, applyToEnd);
                    });
                    return Json.object("ok", true, "measure", measureNum, "feel", feelStr, "apply_to_end", applyToEnd);
                }
        );
    }

    private static McpTool addMeasuresTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "count", prop("integer", "Number of measures to add (1..64, default 1)"),
                        "at_measure", prop("integer", "Optional 1-based position to insert at (omit to append at end)")
                ),
                Collections.emptyList()
        );
        return tool(
                "add_measures",
                "Append or insert one or more empty measures across all tracks.",
                schema,
                args -> {
                    int count = optInt(args, "count", 1);
                    if (count < 1 || count > 64) {
                        throw new IllegalArgumentException("count must be between 1 and 64");
                    }
                    TGSong song = bridge.getSong();
                    if (song == null) {
                        throw new IllegalStateException("No song is open");
                    }
                    Integer insertAt = args.containsKey("at_measure") && args.get("at_measure") != null
                            ? reqInt(args, "at_measure")
                            : null;

                    for (int i = 0; i < count; i++) {
                        int target = (insertAt != null) ? (insertAt + i) : (song.countMeasureHeaders() + 1);
                        bridge.executeAction(TGAddMeasureAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGAddMeasureAction.ATTRIBUTE_MEASURE_NUMBER, target);
                        });
                    }
                    return Json.object("ok", true, "added", count, "measure_count", song.countMeasureHeaders());
                }
        );
    }

    private static McpTool removeMeasureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("measure", prop("integer", "1-based measure number to remove")),
                Json.array("measure")
        );
        return tool(
                "remove_measure",
                "Remove a measure by 1-based measure number across all tracks.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    int measureNum = reqInt(args, "measure");
                    bridge.requireHeader(song, measureNum);
                    bridge.executeAction(TGRemoveMeasureAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGRemoveMeasureAction.ATTRIBUTE_MEASURE_NUMBER, measureNum);
                    });
                    return Json.object("ok", true, "removed_measure", measureNum, "measure_count", song.countMeasureHeaders());
                }
        );
    }

    private static McpTool cleanMeasureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number to clear")
                ),
                Json.array("measure")
        );
        return tool(
                "clean_measure",
                "Clear all notes from a single measure on a track, resetting it to rests.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    bridge.executeAction(TGCleanMeasureAction.NAME, ctx ->
                            TuxGuitarBridge.setCommonContext(ctx, song, track, measure));
                    return Json.object("ok", true, "track", track.getNumber(), "measure", measure.getNumber());
                }
        );
    }

    private static McpTool copyMeasureTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "from_measure", prop("integer", "1-based source measure number"),
                        "to_measure", prop("integer", "1-based destination measure number (can also be copied across tracks with to_track)"),
                        "to_track", prop("integer", "Optional destination 1-based track number (defaults to track)")
                ),
                Json.array("from_measure", "to_measure")
        );
        return tool(
                "copy_measure",
                "Copy all beats and notes from one measure to another (same track or another track) with undo support.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    int srcTrackNum = optInt(args, "track", 1);
                    int dstTrackNum = optInt(args, "to_track", srcTrackNum);
                    TGTrack srcTrack = bridge.requireTrack(song, srcTrackNum);
                    TGTrack dstTrack = bridge.requireTrack(song, dstTrackNum);
                    TGMeasure srcMeasure = bridge.requireMeasure(srcTrack, reqInt(args, "from_measure"));
                    TGMeasure dstMeasure = bridge.requireMeasure(dstTrack, reqInt(args, "to_measure"));

                    TGMeasure shiftedCopy = srcMeasure.clone(bridge.getFactory(), dstMeasure.getHeader());
                    long tickDelta = dstMeasure.getStart() - srcMeasure.getStart();
                    long preciseDelta = dstMeasure.getPreciseStart() - srcMeasure.getPreciseStart();
                    for (int b = 0; b < shiftedCopy.countBeats(); b++) {
                        TGBeat beat = shiftedCopy.getBeat(b);
                        if (tickDelta != 0) {
                            beat.setStart(beat.getStart() + tickDelta);
                        }
                        Long origPrecise = (b < srcMeasure.countBeats()) ? srcMeasure.getBeat(b).getPreciseStart() : null;
                        long preciseStart = (origPrecise != null)
                                ? (origPrecise + preciseDelta)
                                : TGDuration.toPreciseTime(beat.getStart());
                        beat.setPreciseStart(preciseStart);
                    }

                    bridge.executeAction(TGCopyMeasureFromAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, dstTrack, dstMeasure);
                        ctx.setAttribute(TGCopyMeasureFromAction.ATTRIBUTE_FROM, shiftedCopy);
                    });
                    bridge.getSongManager().updatePreciseStart(dstTrack);
                    return Json.object(
                            "ok", true,
                            "from_track", srcTrack.getNumber(),
                            "from_measure", srcMeasure.getNumber(),
                            "to_track", dstTrack.getNumber(),
                            "to_measure", dstMeasure.getNumber()
                    );
                }
        );
    }

    private static McpTool setRepeatTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "measure", prop("integer", "1-based measure number"),
                        "repeat_open", prop("boolean", "Set or clear open repeat barline at start of measure"),
                        "repeat_close", prop("integer", "Number of repeats at end of measure (0 to remove, 1..99 to repeat)"),
                        "repeat_alternative", prop("integer", "Bitmask for alternate endings (e.g. 1=1st ending, 2=2nd ending, 3=1st&2nd, 0=none)")
                ),
                Json.array("measure")
        );
        return tool(
                "set_repeat",
                "Set open repeat, close repeat count, or alternate ending on a measure.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    int measureNum = reqInt(args, "measure");
                    TGMeasureHeader header = bridge.requireHeader(song, measureNum);

                    if (args.containsKey("repeat_open") && args.get("repeat_open") != null) {
                        boolean desired = optBool(args, "repeat_open", false);
                        if (header.isRepeatOpen() != desired) {
                            bridge.executeAction(TGRepeatOpenAction.NAME, ctx -> {
                                ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                                ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                            });
                        }
                    }
                    if (args.containsKey("repeat_close") && args.get("repeat_close") != null) {
                        int count = reqInt(args, "repeat_close");
                        if (count < 0 || count > 99) {
                            throw new IllegalArgumentException("repeat_close must be 0..99");
                        }
                        bridge.executeAction(TGRepeatCloseAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                            ctx.setAttribute(TGRepeatCloseAction.ATTRIBUTE_REPEAT_COUNT, count);
                        });
                    }
                    if (args.containsKey("repeat_alternative") && args.get("repeat_alternative") != null) {
                        int alt = reqInt(args, "repeat_alternative");
                        if (alt < 0 || alt > 255) {
                            throw new IllegalArgumentException("repeat_alternative bitmask must be 0..255");
                        }
                        bridge.executeAction(TGRepeatAlternativeAction.NAME, ctx -> {
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, header);
                            ctx.setAttribute(TGRepeatAlternativeAction.ATTRIBUTE_REPEAT_ALTERNATIVE, alt);
                        });
                    }
                    return Json.object(
                            "ok", true,
                            "measure", measureNum,
                            "repeat_open", header.isRepeatOpen(),
                            "repeat_close", header.getRepeatClose(),
                            "repeat_alternative", header.getRepeatAlternative()
                    );
                }
        );
    }

    private static McpTool setMarkerTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "measure", prop("integer", "1-based measure number"),
                        "title", prop("string", "Section marker label (e.g. 'Intro', 'Verse 1', 'Chorus', 'Solo')"),
                        "color", propEnum("string", "Optional marker color: red, green, blue, black (default red)",
                                Json.array("red", "green", "blue", "black"))
                ),
                Json.array("measure", "title")
        );
        return tool(
                "set_marker",
                "Add or update a named section marker (e.g. Intro, Verse, Chorus, Bridge) on a measure.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    int measureNum = reqInt(args, "measure");
                    bridge.requireHeader(song, measureNum);
                    String title = reqString(args, "title");
                    String colorName = optString(args, "color", "red");

                    TGMarker marker = bridge.getFactory().newMarker();
                    marker.setMeasure(measureNum);
                    marker.setTitle(title);
                    marker.setColor(resolveColor(bridge, colorName));

                    bridge.executeAction(TGUpdateMarkerAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_MARKER, marker);
                    });
                    return Json.object("ok", true, "measure", measureNum, "title", title);
                }
        );
    }

    private static McpTool removeMarkerTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("measure", prop("integer", "1-based measure number whose marker should be removed")),
                Json.array("measure")
        );
        return tool(
                "remove_marker",
                "Remove the section marker on a measure.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    int measureNum = reqInt(args, "measure");
                    TGMeasureHeader header = bridge.requireHeader(song, measureNum);
                    TGMarker existing = header.getMarker();
                    if (existing == null) {
                        return Json.object("ok", true, "removed", false, "message", "No marker on measure " + measureNum);
                    }
                    bridge.executeAction(TGRemoveMarkerAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_MARKER, existing);
                    });
                    return Json.object("ok", true, "removed", true, "measure", measureNum);
                }
        );
    }

    private static TGColor resolveColor(TuxGuitarBridge bridge, String name) {
        TGColor c = bridge.getFactory().newColor();
        switch (name) {
            case "green": c.setR(0); c.setG(160); c.setB(0); break;
            case "blue":  c.setR(0); c.setG(80);  c.setB(220); break;
            case "black": c.setR(0); c.setG(0);   c.setB(0); break;
            default:      c.setR(220); c.setG(30); c.setB(30); break;
        }
        return c;
    }
}
