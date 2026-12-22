package app.tuxguitar.mcp.bridge;

import app.tuxguitar.action.TGActionContext;
import app.tuxguitar.action.TGActionException;
import app.tuxguitar.action.TGActionManager;
import app.tuxguitar.document.TGDocumentContextAttributes;
import app.tuxguitar.document.TGDocumentManager;
import app.tuxguitar.editor.TGEditorManager;
import app.tuxguitar.player.base.MidiPlayer;
import app.tuxguitar.song.factory.TGFactory;
import app.tuxguitar.song.managers.TGSongManager;
import app.tuxguitar.song.models.TGChannel;
import app.tuxguitar.song.models.TGDivisionType;
import app.tuxguitar.song.models.TGDuration;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGMeasureHeader;
import app.tuxguitar.song.models.TGSong;
import app.tuxguitar.song.models.TGString;
import app.tuxguitar.song.models.TGTrack;
import app.tuxguitar.util.TGContext;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/**
 * Thread-safe bridge to TuxGuitar's document model, action manager, editor lock, and MIDI player.
 * All mutations execute through {@link TGActionManager} so TuxGuitar automatically handles
 * UI redraws, song caches, and native undo/redo history.
 */
public final class TuxGuitarBridge {

    private static final String[] NOTE_NAMES = {
            "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };

    private final TGContext context;
    private final Object operationLock = new Object();

    public TuxGuitarBridge(TGContext context) {
        this.context = context;
    }

    public TGContext getContext() {
        return context;
    }

    public TGDocumentManager getDocumentManager() {
        return TGDocumentManager.getInstance(context);
    }

    public TGSongManager getSongManager() {
        return getDocumentManager().getSongManager();
    }

    public TGSong getSong() {
        return getDocumentManager().getSong();
    }

    public TGFactory getFactory() {
        return getSongManager().getFactory();
    }

    public TGActionManager getActionManager() {
        return TGActionManager.getInstance(context);
    }

    public TGEditorManager getEditorManager() {
        return TGEditorManager.getInstance(context);
    }

    public MidiPlayer getMidiPlayer() {
        return MidiPlayer.getInstance(context);
    }

    /**
     * Executes a read operation under TuxGuitar's editor lock to guarantee a consistent snapshot.
     */
    public <T> T readLocked(Callable<T> task) throws Exception {
        synchronized (operationLock) {
            TGEditorManager editor = getEditorManager();
            editor.lock();
            try {
                return task.call();
            } finally {
                editor.unlock();
            }
        }
    }

    /**
     * Executes a TuxGuitar action through {@link TGActionManager}.
     * Attributes are populated on a fresh action context before dispatch.
     */
    public TGActionContext executeAction(String actionName, Consumer<TGActionContext> configurator)
            throws TGActionException {
        synchronized (operationLock) {
            TGActionManager actionManager = getActionManager();
            TGActionContext actionContext = actionManager.createActionContext();
            if (configurator != null) {
                configurator.accept(actionContext);
            }
            actionManager.execute(actionName, actionContext);
            return actionContext;
        }
    }

    public TGActionContext executeAction(String actionName) throws TGActionException {
        return executeAction(actionName, null);
    }

    /**
     * Finds a track by 1-based track number (e.g. 1 = first track).
     */
    public TGTrack requireTrack(TGSong song, int trackNumber) {
        if (song == null) {
            throw new IllegalStateException("No song is currently open in TuxGuitar");
        }
        TGTrack track = getSongManager().getTrack(song, trackNumber);
        if (track == null) {
            throw new IllegalArgumentException(
                    "Track " + trackNumber + " not found (song has " + song.countTracks() + " track(s))");
        }
        return track;
    }

    /**
     * Finds a measure by 1-based measure number.
     */
    public TGMeasure requireMeasure(TGTrack track, int measureNumber) {
        if (measureNumber < 1 || measureNumber > track.countMeasures()) {
            throw new IllegalArgumentException(
                    "Measure " + measureNumber + " out of range (1.." + track.countMeasures() + ")");
        }
        TGMeasure measure = getSongManager().getTrackManager().getMeasure(track, measureNumber);
        if (measure == null) {
            throw new IllegalArgumentException("Measure " + measureNumber + " not found");
        }
        return measure;
    }

    /**
     * Finds a measure header by 1-based measure number.
     */
    public TGMeasureHeader requireHeader(TGSong song, int measureNumber) {
        if (song == null) {
            throw new IllegalStateException("No song is currently open in TuxGuitar");
        }
        if (measureNumber < 1 || measureNumber > song.countMeasureHeaders()) {
            throw new IllegalArgumentException(
                    "Measure " + measureNumber + " out of range (1.." + song.countMeasureHeaders() + ")");
        }
        TGMeasureHeader header = getSongManager().getMeasureHeader(song, measureNumber);
        if (header == null) {
            throw new IllegalArgumentException("Measure header " + measureNumber + " not found");
        }
        return header;
    }

    /**
     * Finds a string on a track by 1-based string number (1 = top/highest string).
     */
    public TGString requireString(TGTrack track, int stringNumber) {
        List<TGString> strings = track.getStrings();
        for (TGString s : strings) {
            if (s.getNumber() == stringNumber) {
                return s;
            }
        }
        throw new IllegalArgumentException(
                "String " + stringNumber + " not found on track " + track.getNumber()
                        + " (valid: 1.." + track.stringCount() + ")");
    }

    public TGChannel findChannel(TGSong song, int channelId) {
        return getSongManager().getChannel(song, channelId);
    }

    /**
     * Creates a {@link TGDuration} from standard musical values:
     * 1 (whole), 2 (half), 4 (quarter), 8 (eighth), 16 (sixteenth), 32, 64.
     */
    public TGDuration createDuration(int value, boolean dotted, boolean doubleDotted, int enters, int times) {
        switch (value) {
            case TGDuration.WHOLE:
            case TGDuration.HALF:
            case TGDuration.QUARTER:
            case TGDuration.EIGHTH:
            case TGDuration.SIXTEENTH:
            case TGDuration.THIRTY_SECOND:
            case TGDuration.SIXTY_FOURTH:
                break;
            default:
                throw new IllegalArgumentException(
                        "Invalid duration value " + value + " (allowed: 1, 2, 4, 8, 16, 32, 64)");
        }
        TGDuration duration = getFactory().newDuration();
        duration.setValue(value);
        duration.setDotted(dotted);
        duration.setDoubleDotted(doubleDotted);
        if (enters > 1 && times > 0) {
            TGDivisionType div = duration.getDivision();
            div.setEnters(enters);
            div.setTimes(times);
        }
        return duration;
    }

    /**
     * Converts a 1-based beat position within a measure (e.g. 1.0, 1.5, 2.0, 2.25)
     * into an absolute song tick.
     */
    public static long beatToAbsoluteTick(TGMeasure measure, double beatOneBased) {
        if (beatOneBased < 1.0) {
            throw new IllegalArgumentException("beat must be >= 1.0 (got " + beatOneBased + ")");
        }
        long offset = Math.round((beatOneBased - 1.0) * TGDuration.QUARTER_TIME);
        if (offset >= measure.getLength()) {
            throw new IllegalArgumentException(
                    "beat " + beatOneBased + " exceeds measure " + measure.getNumber()
                            + " length (" + (measure.getLength() / (double) TGDuration.QUARTER_TIME) + " quarter beats)");
        }
        return measure.getStart() + offset;
    }

    /**
     * Converts an absolute song tick into a 1-based beat offset within a measure.
     */
    public static double absoluteTickToBeat(TGMeasure measure, long absoluteTick) {
        double raw = 1.0 + ((absoluteTick - measure.getStart()) / (double) TGDuration.QUARTER_TIME);
        return Math.round(raw * 10000.0) / 10000.0;
    }

    /**
     * Formats a MIDI pitch (0..127) as a note name like "E2", "A2", "C4".
     */
    public static String midiToNoteName(int midi) {
        if (midi < 0 || midi > 127) {
            return String.valueOf(midi);
        }
        int octave = (midi / 12) - 1;
        return NOTE_NAMES[midi % 12] + octave;
    }

    public static void setCommonContext(TGActionContext ctx, TGSong song, TGTrack track, TGMeasure measure) {
        if (song != null) {
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_SONG, song);
        }
        if (track != null) {
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_TRACK, track);
        }
        if (measure != null) {
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_MEASURE, measure);
            ctx.setAttribute(TGDocumentContextAttributes.ATTRIBUTE_HEADER, measure.getHeader());
        }
    }
}
