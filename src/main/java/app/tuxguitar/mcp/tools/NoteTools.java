package app.tuxguitar.mcp.tools;

import app.tuxguitar.action.TGActionException;
import app.tuxguitar.document.TGDocumentContextAttributes;
import app.tuxguitar.editor.action.edit.TGRedoAction;
import app.tuxguitar.editor.action.edit.TGUndoAction;
import app.tuxguitar.editor.action.effect.TGChangeAccentuatedNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeBendNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeDeadNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeGhostNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeHammerNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeHarmonicNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeHeavyAccentuatedNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeLetRingAction;
import app.tuxguitar.editor.action.effect.TGChangePalmMuteAction;
import app.tuxguitar.editor.action.effect.TGChangeSlideNoteAction;
import app.tuxguitar.editor.action.effect.TGChangeStaccatoAction;
import app.tuxguitar.editor.action.effect.TGChangeVibratoNoteAction;
import app.tuxguitar.editor.action.measure.TGCleanMeasureAction;
import app.tuxguitar.editor.action.note.TGChangeNoteAction;
import app.tuxguitar.editor.action.note.TGChangeTiedNoteAction;
import app.tuxguitar.editor.action.note.TGDeleteNoteAction;
import app.tuxguitar.editor.action.note.TGInsertChordAction;
import app.tuxguitar.editor.action.note.TGInsertTextAction;
import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.song.models.TGBeat;
import app.tuxguitar.song.models.TGChord;
import app.tuxguitar.song.models.TGDuration;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGNote;
import app.tuxguitar.song.models.TGNoteEffect;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGString;
import app.tuxguitar.song.models.TGTrack;
import app.tuxguitar.song.models.TGVelocities;
import app.tuxguitar.song.models.TGVoice;
import app.tuxguitar.song.models.effects.TGEffectBend;
import app.tuxguitar.song.models.effects.TGEffectHarmonic;
import app.tuxguitar.util.TGNoteRange;

import java.util.List;
import java.util.Map;

import static app.tuxguitar.mcp.tools.TuxGuitarTools.*;

/**
 * Note, effect, chord, beat-text, and undo/redo tools.
 */
final class NoteTools {

    private NoteTools() {}

    static void register(ToolRegistry registry, TuxGuitarBridge bridge) {
        registry.register(setNoteTool(bridge));
        registry.register(writeMeasureNotesTool(bridge));
        registry.register(deleteNoteTool(bridge));
        registry.register(setNoteEffectTool(bridge));
        registry.register(setChordTool(bridge));
        registry.register(setBeatTextTool(bridge));
        registry.register(undoTool(bridge));
        registry.register(redoTool(bridge));
    }

    private static McpTool setNoteTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "beat", prop("number", "1-based quarter-note beat position in measure (e.g. 1.0, 1.5, 2.0, 2.25)"),
                        "string", prop("integer", "1-based string number (1 = highest string)"),
                        "fret", prop("integer", "Fret number (0..29) on pitched tracks, or GM MIDI percussion key (e.g. 36=kick, 38=snare, 42=hi-hat) on percussion tracks"),
                        "duration", prop("integer", "Note duration: 1=whole, 2=half, 4=quarter, 8=eighth, 16=sixteenth, 32, 64 (default 4)"),
                        "dotted", prop("boolean", "Dotted duration (default false)"),
                        "tuplet", prop("string", "Optional tuplet ratio like '3:2' (triplet) or '5:4'"),
                        "velocity", prop("integer", "MIDI velocity 15..127 (default 95)"),
                        "voice", prop("integer", "Voice index 0 or 1 (default 0)")
                ),
                Json.array("measure", "beat", "string", "fret")
        );
        return tool(
                "set_note",
                "Insert or update a single note (or drum hit on a percussion track) at a beat position in a measure.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    double beatPos = reqDouble(args, "beat");
                    int stringNum = reqInt(args, "string");
                    int fret = reqInt(args, "fret");
                    int durVal = optInt(args, "duration", TGDuration.QUARTER);
                    boolean dotted = optBool(args, "dotted", false);
                    int[] tuplet = parseTuplet(optString(args, "tuplet", null));
                    int velocity = clamp(optInt(args, "velocity", TGVelocities.DEFAULT), 1, 127);
                    int voiceIndex = optInt(args, "voice", 0);

                    TGString tgString = bridge.requireString(track, stringNum);
                    long absTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                    TGDuration duration = bridge.createDuration(durVal, dotted, false, tuplet[0], tuplet[1]);
                    TGVoice voice = bridge.getFactory().newVoice(voiceIndex);

                    bridge.executeAction(TGChangeNoteAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_POSITION, absTick);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_FRET, fret);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_VELOCITY, velocity);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_STRING, tgString);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_DURATION, duration);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_VOICE, voice);
                    });

                    return Json.object(
                            "ok", true,
                            "track", track.getNumber(),
                            "measure", measure.getNumber(),
                            "beat", beatPos,
                            "string", stringNum,
                            "fret", fret,
                            "duration", durVal
                    );
                }
        );
    }

    private static McpTool writeMeasureNotesTool(TuxGuitarBridge bridge) {
        Map<String, Object> noteItemSchema = Json.object(
                "type", "object",
                "properties", Json.object(
                        "beat", prop("number", "1-based quarter-note beat position (e.g. 1.0, 1.5, 2.0)"),
                        "string", prop("integer", "1-based string number"),
                        "fret", prop("integer", "Fret number (or GM percussion MIDI note for drum tracks)"),
                        "duration", prop("integer", "Duration: 1, 2, 4, 8, 16, 32, 64 (default 8)"),
                        "dotted", prop("boolean", "Dotted duration (default false)"),
                        "tuplet", prop("string", "Optional tuplet ratio like '3:2'"),
                        "velocity", prop("integer", "Velocity 15..127 (default 95)"),
                        "voice", prop("integer", "Voice 0 or 1 (default 0)"),
                        "effects", Json.object(
                                "type", "array",
                                "description", "Optional list of effects to enable on this note (e.g. ['palm_mute','accent','hammer_on','slide','ghost_note','dead_note','let_ring','staccato','vibrato','bend_half','bend_full','harmonic_natural'])",
                                "items", Json.object("type", "string")
                        )
                ),
                "required", Json.array("beat", "string", "fret")
        );
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "clear_first", prop("boolean", "Clear existing notes in the measure first (default true)"),
                        "notes", Json.object(
                                "type", "array",
                                "description", "List of notes/drum hits to write into the measure",
                                "items", noteItemSchema
                        )
                ),
                Json.array("measure", "notes")
        );
        return tool(
                "write_measure_notes",
                "Batch-write a full measure of notes, chords, effects, or drum hits in one call (optionally clearing the measure first). Ideal for riffs, chords, and drum grooves.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    boolean clearFirst = optBool(args, "clear_first", true);

                    Object rawNotes = args.get("notes");
                    if (!(rawNotes instanceof List<?>)) {
                        throw new IllegalArgumentException("notes must be an array");
                    }
                    List<?> notesList = (List<?>) rawNotes;

                    if (clearFirst) {
                        bridge.executeAction(TGCleanMeasureAction.NAME, ctx ->
                                TuxGuitarBridge.setCommonContext(ctx, song, track, measure));
                    }

                    int written = 0;
                    for (Object item : notesList) {
                        if (!(item instanceof Map<?, ?>)) {
                            throw new IllegalArgumentException("Each item in notes must be an object");
                        }
                        @SuppressWarnings("unchecked")
                        Map<String, Object> n = (Map<String, Object>) item;
                        double beatPos = reqDouble(n, "beat");
                        int stringNum = reqInt(n, "string");
                        int fret = reqInt(n, "fret");
                        int durVal = optInt(n, "duration", TGDuration.EIGHTH);
                        boolean dotted = optBool(n, "dotted", false);
                        int[] tuplet = parseTuplet(optString(n, "tuplet", null));
                        int velocity = clamp(optInt(n, "velocity", TGVelocities.DEFAULT), 1, 127);
                        int voiceIndex = optInt(n, "voice", 0);

                        TGString tgString = bridge.requireString(track, stringNum);
                        long absTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                        TGDuration duration = bridge.createDuration(durVal, dotted, false, tuplet[0], tuplet[1]);
                        TGVoice voice = bridge.getFactory().newVoice(voiceIndex);

                        bridge.executeAction(TGChangeNoteAction.NAME, ctx -> {
                            TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_POSITION, absTick);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_FRET, fret);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_VELOCITY, velocity);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_STRING, tgString);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_DURATION, duration);
                            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_VOICE, voice);
                        });

                        if (n.get("effects") instanceof List<?>) {
                            TGNote placed = findNote(measure, absTick, stringNum, voiceIndex);
                            if (placed != null) {
                                for (Object fxObj : (List<?>) n.get("effects")) {
                                    applyEffect(bridge, song, track, measure, placed, String.valueOf(fxObj), true);
                                }
                            }
                        }
                        written++;
                    }

                    return Json.object(
                            "ok", true,
                            "track", track.getNumber(),
                            "measure", measure.getNumber(),
                            "notes_written", written
                    );
                }
        );
    }

    private static McpTool deleteNoteTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "beat", prop("number", "1-based quarter-note beat position of the note"),
                        "string", prop("integer", "1-based string number of the note"),
                        "voice", prop("integer", "Voice index 0 or 1 (default 0)")
                ),
                Json.array("measure", "beat", "string")
        );
        return tool(
                "delete_note",
                "Delete a specific note at (track, measure, beat, string).",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    double beatPos = reqDouble(args, "beat");
                    int stringNum = reqInt(args, "string");
                    int voiceIndex = optInt(args, "voice", 0);

                    long targetTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                    TGNote targetNote = findNote(measure, targetTick, stringNum, voiceIndex);
                    if (targetNote == null) {
                        throw new IllegalArgumentException(
                                "No note found at measure " + measure.getNumber()
                                        + ", beat " + beatPos + ", string " + stringNum);
                    }

                    bridge.executeAction(TGDeleteNoteAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE, targetNote);
                    });
                    return Json.object("ok", true, "deleted", true);
                }
        );
    }

    private static McpTool setNoteEffectTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "beat", prop("number", "1-based beat position of the note"),
                        "string", prop("integer", "1-based string number of the note"),
                        "voice", prop("integer", "Voice index 0 or 1 (default 0)"),
                        "effect", propEnum("string", "Technique/articulation to apply", Json.array(
                                "hammer_on", "slide", "palm_mute", "dead_note", "ghost_note",
                                "accent", "heavy_accent", "let_ring", "staccato", "vibrato",
                                "tied", "bend_half", "bend_full", "bend_full_release",
                                "harmonic_natural", "harmonic_artificial", "harmonic_pinch"
                        )),
                        "enabled", prop("boolean", "True to enable effect, false to clear it (default true)")
                ),
                Json.array("measure", "beat", "string", "effect")
        );
        return tool(
                "set_note_effect",
                "Apply or remove an expressive technique on an existing note (hammer-on/pull-off, slide, palm mute, dead note, ghost note, accent, heavy accent, let ring, staccato, vibrato, tie, bend, harmonic).",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    double beatPos = reqDouble(args, "beat");
                    int stringNum = reqInt(args, "string");
                    int voiceIndex = optInt(args, "voice", 0);
                    String effect = reqString(args, "effect");
                    boolean enabled = optBool(args, "enabled", true);

                    long targetTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                    TGNote note = findNote(measure, targetTick, stringNum, voiceIndex);
                    if (note == null) {
                        throw new IllegalArgumentException(
                                "No note found at measure " + measure.getNumber()
                                        + ", beat " + beatPos + ", string " + stringNum);
                    }
                    applyEffect(bridge, song, track, measure, note, effect, enabled);
                    return Json.object("ok", true, "effect", effect, "enabled", enabled);
                }
        );
    }

    private static McpTool setChordTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "beat", prop("number", "1-based beat position where a beat exists (default 1.0)"),
                        "name", prop("string", "Chord symbol name (e.g. 'Em', 'G', 'Am7', 'D/F#')"),
                        "frets", Json.object(
                                "type", "array",
                                "description", "Fret per string from string 1 (highest) to lowest; use -1 for muted/unplayed strings (e.g. Em = [0,0,0,2,2,0])",
                                "items", Json.object("type", "integer")
                        ),
                        "first_fret", prop("integer", "Diagram starting fret (default 1)")
                ),
                Json.array("measure", "name", "frets")
        );
        return tool(
                "set_chord",
                "Attach a chord name and fingering diagram to a beat (e.g. Em, G, Cmaj7).",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    double beatPos = args.containsKey("beat") ? reqDouble(args, "beat") : 1.0;
                    String chordName = reqString(args, "name");
                    int firstFret = optInt(args, "first_fret", 1);

                    long targetTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                    TGBeat beat = findBeat(measure, targetTick);
                    if (beat == null) {
                        throw new IllegalArgumentException("No beat exists at measure " + measure.getNumber() + " beat " + beatPos);
                    }
                    Object rawFrets = args.get("frets");
                    if (!(rawFrets instanceof List<?>)) {
                        throw new IllegalArgumentException("frets must be an array of integers");
                    }
                    List<?> frets = (List<?>) rawFrets;
                    TGChord chord = bridge.getFactory().newChord(track.stringCount());
                    chord.setName(chordName);
                    chord.setFirstFret(firstFret);
                    for (int i = 0; i < Math.min(frets.size(), track.stringCount()); i++) {
                        int fretVal = (frets.get(i) instanceof Number) ? ((Number) frets.get(i)).intValue() : -1;
                        chord.addFretValue(i, fretVal);
                    }

                    bridge.executeAction(TGInsertChordAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_BEAT, beat);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_CHORD, chord);
                    });
                    return Json.object("ok", true, "measure", measure.getNumber(), "beat", beatPos, "chord", chordName);
                }
        );
    }

    private static McpTool setBeatTextTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "track", prop("integer", "1-based track number (default 1)"),
                        "measure", prop("integer", "1-based measure number"),
                        "beat", prop("number", "1-based beat position where a beat exists (default 1.0)"),
                        "text", prop("string", "Annotation text (e.g. 'P.M.', 'Let ring', 'Riff A', 'Fill')")
                ),
                Json.array("measure", "text")
        );
        return tool(
                "set_beat_text",
                "Attach a text annotation above a beat in a measure.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack track = bridge.requireTrack(song, optInt(args, "track", 1));
                    TGMeasure measure = bridge.requireMeasure(track, reqInt(args, "measure"));
                    double beatPos = args.containsKey("beat") ? reqDouble(args, "beat") : 1.0;
                    String text = reqString(args, "text");

                    long targetTick = TuxGuitarBridge.beatToAbsoluteTick(measure, beatPos);
                    TGBeat beat = findBeat(measure, targetTick);
                    if (beat == null) {
                        throw new IllegalArgumentException("No beat exists at measure " + measure.getNumber() + " beat " + beatPos);
                    }
                    bridge.executeAction(TGInsertTextAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_BEAT, beat);
                        ctx.setAttribute(TGInsertTextAction.ATTRIBUTE_TEXT_VALUE, text);
                    });
                    return Json.object("ok", true, "measure", measure.getNumber(), "beat", beatPos, "text", text);
                }
        );
    }

    private static McpTool undoTool(TuxGuitarBridge bridge) {
        return tool(
                "undo",
                "Trigger TuxGuitar's native undo action.",
                emptySchema(),
                args -> {
                    bridge.executeAction(TGUndoAction.NAME);
                    return Json.object("ok", true, "action", "undo");
                }
        );
    }

    private static McpTool redoTool(TuxGuitarBridge bridge) {
        return tool(
                "redo",
                "Trigger TuxGuitar's native redo action.",
                emptySchema(),
                args -> {
                    bridge.executeAction(TGRedoAction.NAME);
                    return Json.object("ok", true, "action", "redo");
                }
        );
    }

    // -------------------------------------------------------------------------
    // Effect helpers
    // -------------------------------------------------------------------------

    private static void applyEffect(
            TuxGuitarBridge bridge, TGSong song, TGTrack track, TGMeasure measure,
            TGNote note, String effect, boolean enabled) throws TGActionException {
        TGNoteEffect fx = note.getEffect();
        TGNoteRange range = TGNoteRange.single(note);

        switch (effect) {
            case "hammer_on":
                if (fx.isHammer() != enabled) execNoteRangeEffect(bridge, TGChangeHammerNoteAction.NAME, song, track, measure, note, range);
                return;
            case "slide":
                if (fx.isSlide() != enabled) execNoteRangeEffect(bridge, TGChangeSlideNoteAction.NAME, song, track, measure, note, range);
                return;
            case "palm_mute":
                if (fx.isPalmMute() != enabled) execNoteRangeEffect(bridge, TGChangePalmMuteAction.NAME, song, track, measure, note, range);
                return;
            case "dead_note":
                if (fx.isDeadNote() != enabled) execNoteRangeEffect(bridge, TGChangeDeadNoteAction.NAME, song, track, measure, note, range);
                return;
            case "ghost_note":
                if (fx.isGhostNote() != enabled) execNoteRangeEffect(bridge, TGChangeGhostNoteAction.NAME, song, track, measure, note, range);
                return;
            case "accent":
                if (fx.isAccentuatedNote() != enabled) execNoteRangeEffect(bridge, TGChangeAccentuatedNoteAction.NAME, song, track, measure, note, range);
                return;
            case "heavy_accent":
                if (fx.isHeavyAccentuatedNote() != enabled) execNoteRangeEffect(bridge, TGChangeHeavyAccentuatedNoteAction.NAME, song, track, measure, note, range);
                return;
            case "let_ring":
                if (fx.isLetRing() != enabled) execNoteRangeEffect(bridge, TGChangeLetRingAction.NAME, song, track, measure, note, range);
                return;
            case "staccato":
                if (fx.isStaccato() != enabled) execNoteRangeEffect(bridge, TGChangeStaccatoAction.NAME, song, track, measure, note, range);
                return;
            case "vibrato":
                if (fx.isVibrato() != enabled) execNoteRangeEffect(bridge, TGChangeVibratoNoteAction.NAME, song, track, measure, note, range);
                return;
            case "tied":
                if (note.isTiedNote() != enabled) {
                    bridge.executeAction(TGChangeTiedNoteAction.NAME, ctx -> {
                        TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE, note);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE_RANGE, range);
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_BEAT, note.getVoice().getBeat());
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_VOICE, note.getVoice());
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_STRING, track.getString(note.getString()));
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_DURATION, note.getVoice().getDuration());
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_POSITION, note.getVoice().getBeat().getStart());
                    });
                }
                return;
            case "bend_half":
            case "bend_full":
            case "bend_full_release": {
                TGEffectBend bend = null;
                if (enabled) {
                    bend = bridge.getFactory().newEffectBend();
                    int step = "bend_half".equals(effect) ? 2 : 4; // 2 quarter-tones = half step, 4 = full step
                    bend.addPoint(0, 0);
                    if ("bend_full_release".equals(effect)) {
                        bend.addPoint(3, step);
                        bend.addPoint(6, step);
                        bend.addPoint(9, 0);
                        bend.addPoint(12, 0);
                    } else {
                        bend.addPoint(6, step);
                        bend.addPoint(12, step);
                    }
                }
                final TGEffectBend bendEffect = bend;
                bridge.executeAction(TGChangeBendNoteAction.NAME, ctx -> {
                    TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                    ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE, note);
                    ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE_RANGE, range);
                    ctx.setAttribute(TGChangeBendNoteAction.ATTRIBUTE_EFFECT, bendEffect);
                });
                return;
            }
            case "harmonic_natural":
            case "harmonic_artificial":
            case "harmonic_pinch": {
                TGEffectHarmonic harmonic = null;
                if (enabled) {
                    harmonic = bridge.getFactory().newEffectHarmonic();
                    if ("harmonic_artificial".equals(effect)) {
                        harmonic.setType(TGEffectHarmonic.TYPE_ARTIFICIAL);
                        harmonic.setData(12);
                    } else if ("harmonic_pinch".equals(effect)) {
                        harmonic.setType(TGEffectHarmonic.TYPE_PINCH);
                        harmonic.setData(12);
                    } else {
                        harmonic.setType(TGEffectHarmonic.TYPE_NATURAL);
                    }
                }
                final TGEffectHarmonic harmonicEffect = harmonic;
                bridge.executeAction(TGChangeHarmonicNoteAction.NAME, ctx -> {
                    TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
                    ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE, note);
                    ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE_RANGE, range);
                    ctx.setAttribute(TGChangeHarmonicNoteAction.ATTRIBUTE_EFFECT, harmonicEffect);
                });
                return;
            }
            default:
                throw new IllegalArgumentException("Unknown effect: " + effect);
        }
    }

    private static void execNoteRangeEffect(
            TuxGuitarBridge bridge, String actionName,
            TGSong song, TGTrack track, TGMeasure measure, TGNote note, TGNoteRange range) throws TGActionException {
        bridge.executeAction(actionName, ctx -> {
            TuxGuitarBridge.setCommonContext(ctx, song, track, measure);
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE, note);
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_NOTE_RANGE, range);
        });
    }

    static int[] parseTuplet(String tuplet) {
        if (tuplet == null || tuplet.trim().isEmpty()) {
            return new int[]{1, 1};
        }
        String[] parts = tuplet.trim().split(":");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid tuplet format '" + tuplet + "' (expected e.g. '3:2')");
        }
        int enters = Integer.parseInt(parts[0].trim());
        int times = Integer.parseInt(parts[1].trim());
        if (enters < 1 || times < 1) {
            throw new IllegalArgumentException("Invalid tuplet values: " + tuplet);
        }
        return new int[]{enters, times};
    }
}
