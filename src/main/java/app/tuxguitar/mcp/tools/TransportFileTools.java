package app.tuxguitar.mcp.tools;

import app.tuxguitar.app.action.impl.file.TGReadURLAction;
import app.tuxguitar.app.action.impl.file.TGWriteFileAction;
import app.tuxguitar.app.action.impl.transport.TGTransportMetronomeAction;
import app.tuxguitar.app.action.impl.transport.TGTransportPlayPauseAction;
import app.tuxguitar.app.action.impl.transport.TGTransportSetLoopEHeaderAction;
import app.tuxguitar.app.action.impl.transport.TGTransportSetLoopSHeaderAction;
import app.tuxguitar.app.action.impl.transport.TGTransportStopAction;
import app.tuxguitar.app.document.TGDocument;
import app.tuxguitar.app.document.TGDocumentListManager;
import app.tuxguitar.document.TGDocumentContextAttributes;
import app.tuxguitar.editor.TGEditorManager;
import app.tuxguitar.editor.action.file.TGWriteSongAction;
import app.tuxguitar.io.base.TGFileFormat;
import app.tuxguitar.io.base.TGFileFormatManager;
import app.tuxguitar.io.base.TGFileFormatUtils;
import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.player.base.MidiPlayer;
import app.tuxguitar.player.base.MidiPlayerMode;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGTrack;

import java.io.File;
import java.net.URL;
import java.util.Collections;
import java.util.Map;

import static app.tuxguitar.mcp.tools.TuxGuitarTools.*;

/**
 * Playback transport (play, stop, metronome, loop) and file open/save/export tools.
 */
final class TransportFileTools {

    private TransportFileTools() {}

    static void register(ToolRegistry registry, TuxGuitarBridge bridge) {
        registry.register(transportPlayTool(bridge));
        registry.register(transportStopTool(bridge));
        registry.register(setMetronomeTool(bridge));
        registry.register(setLoopTool(bridge));
        registry.register(openFileTool(bridge));
        registry.register(saveFileTool(bridge));
    }

    private static McpTool transportPlayTool(TuxGuitarBridge bridge) {
        return tool(
                "play",
                "Start or pause playback in TuxGuitar.",
                emptySchema(),
                args -> {
                    bridge.executeAction(TGTransportPlayPauseAction.NAME);
                    return Json.object("ok", true, "playing", bridge.getMidiPlayer().isRunning());
                }
        );
    }

    private static McpTool transportStopTool(TuxGuitarBridge bridge) {
        return tool(
                "stop",
                "Stop playback in TuxGuitar.",
                emptySchema(),
                args -> {
                    bridge.executeAction(TGTransportStopAction.NAME);
                    return Json.object("ok", true, "playing", false);
                }
        );
    }

    private static McpTool setMetronomeTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("enabled", prop("boolean", "True to enable metronome, false to disable")),
                Json.array("enabled")
        );
        return tool(
                "set_metronome",
                "Enable or disable TuxGuitar's playback metronome.",
                schema,
                args -> {
                    boolean desired = optBool(args, "enabled", true);
                    MidiPlayer player = bridge.getMidiPlayer();
                    if (player.isMetronomeEnabled() != desired) {
                        bridge.executeAction(TGTransportMetronomeAction.NAME);
                    }
                    return Json.object("ok", true, "metronome_enabled", player.isMetronomeEnabled());
                }
        );
    }

    private static McpTool setLoopTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object(
                        "start_measure", prop("integer", "1-based loop start measure (omit or 0 to clear loop)"),
                        "end_measure", prop("integer", "1-based loop end measure (defaults to start_measure)")
                ),
                Collections.emptyList()
        );
        return tool(
                "set_loop",
                "Set a playback loop range by measure numbers (e.g. loop measures 1..4), or pass start_measure=0 to clear the loop.",
                schema,
                args -> {
                    TGSong song = bridge.getSong();
                    TGTrack firstTrack = bridge.requireTrack(song, 1);
                    MidiPlayer player = bridge.getMidiPlayer();
                    MidiPlayerMode mode = player.getMode();
                    TGDocument doc = TGDocumentListManager.getInstance(bridge.getContext()).findCurrentDocument();
                    int startNum = optInt(args, "start_measure", 0);

                    if (startNum <= 0) {
                        mode.setLoop(false);
                        mode.setLoopSHeader(-1);
                        mode.setLoopEHeader(-1);
                        if (doc != null && doc.getMidiPlayerMode() != null) {
                            doc.getMidiPlayerMode().copyFrom(mode);
                        }
                        TGEditorManager.getInstance(bridge.getContext()).redraw();
                        return Json.object(
                                "ok", true,
                                "loop_enabled", false,
                                "loop_start_measure", mode.getLoopSHeader(),
                                "loop_end_measure", mode.getLoopEHeader()
                        );
                    }

                    int endNum = optInt(args, "end_measure", startNum);
                    if (endNum < startNum) {
                        throw new IllegalArgumentException("end_measure must be >= start_measure");
                    }
                    TGMeasure startM = bridge.requireMeasure(firstTrack, startNum);
                    TGMeasure endM = bridge.requireMeasure(firstTrack, endNum);

                    // TGTransportSetLoop*HeaderAction requires loop mode to be active
                    mode.setLoop(true);
                    if (doc != null && doc.getMidiPlayerMode() != null) {
                        doc.getMidiPlayerMode().setLoop(true);
                    }

                    if (mode.getLoopSHeader() != startNum) {
                        bridge.executeAction(TGTransportSetLoopSHeaderAction.NAME, ctx ->
                                TuxGuitarBridge.setCommonContext(ctx, song, firstTrack, startM));
                    }
                    if (mode.getLoopEHeader() != endNum) {
                        bridge.executeAction(TGTransportSetLoopEHeaderAction.NAME, ctx ->
                                TuxGuitarBridge.setCommonContext(ctx, song, firstTrack, endM));
                    }
                    return Json.object(
                            "ok", true,
                            "loop_enabled", mode.isLoop(),
                            "loop_start_measure", mode.getLoopSHeader(),
                            "loop_end_measure", mode.getLoopEHeader()
                    );
                }
        );
    }

    private static McpTool openFileTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("path", prop("string", "Absolute path to a tab file (.tg, .gp3, .gp4, .gp5, .gpx, .ptb, .mid, .xml)")),
                Json.array("path")
        );
        return tool(
                "open_file",
                "Open a local TuxGuitar, Guitar Pro, PowerTab, MusicXML, or MIDI file in TuxGuitar.",
                schema,
                args -> {
                    String path = reqString(args, "path");
                    File file = new File(path);
                    if (!file.exists() || !file.isFile()) {
                        throw new IllegalArgumentException("File does not exist: " + path);
                    }
                    URL url = file.toURI().toURL();
                    bridge.executeAction(TGReadURLAction.NAME, ctx ->
                            ctx.setAttribute(TGReadURLAction.ATTRIBUTE_URL, url));
                    TGSong song = bridge.getSong();
                    return Json.object(
                            "ok", true,
                            "path", file.getAbsolutePath(),
                            "name", song != null ? nonNull(song.getName()) : "",
                            "track_count", song != null ? song.countTracks() : 0,
                            "measure_count", song != null ? song.countMeasureHeaders() : 0
                    );
                }
        );
    }

    private static McpTool saveFileTool(TuxGuitarBridge bridge) {
        Map<String, Object> schema = schema(
                Json.object("path", prop("string", "Absolute output file path; format is inferred from extension (.tg, .gp5, .gp4, .gp3, .mid, .xml, .ly, .txt, etc.)")),
                Json.array("path")
        );
        return tool(
                "save_file",
                "Save or export the open song to a local file (.tg, .gp5, .gp4, .gp3, .mid, .xml, etc. — inferred from file extension).",
                schema,
                args -> {
                    String path = reqString(args, "path");
                    File file = new File(path);
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IllegalArgumentException("Could not create parent directory: " + parent);
                    }

                    String code = TGFileFormatUtils.getFileFormatCode(file.getName());
                    TGFileFormatManager fm = TGFileFormatManager.getInstance(bridge.getContext());
                    TGFileFormat format = fm.findWriterFileFormatByCode(code);
                    if (format == null) {
                        throw new IllegalArgumentException(
                                "Unsupported write format for extension '." + code + "'. Call list_file_formats to see available formats.");
                    }

                    TGSong song = bridge.getSong();
                    bridge.executeAction(TGWriteFileAction.NAME, ctx -> {
                        ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
                        ctx.setAttribute(TGWriteFileAction.ATTRIBUTE_FILE_NAME, file.getAbsolutePath());
                        ctx.setAttribute(TGWriteSongAction.ATTRIBUTE_FORMAT, format);
                    });
                    return Json.object(
                            "ok", true,
                            "path", file.getAbsolutePath(),
                            "format", format.getName(),
                            "bytes", file.length()
                    );
                }
        );
    }
}
