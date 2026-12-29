package pet.vili.snappit.montage;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import androidx.annotation.NonNull;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONException;

/**
 * Hardware-accelerated native MP4 montage encoder backed by AndroidX Media3
 * Transformer. All Transformer interactions run on the main Looper thread.
 */
@UnstableApi
@CapacitorPlugin(name = "FilmitMontage")
public class FilmitMontagePlugin extends Plugin {
    private static final String MONTAGES_DIR_NAME = "montages";
    private static final long PROGRESS_POLL_MS = 150L;
    private static final int DEFAULT_WIDTH = 720;
    private static final int DEFAULT_HEIGHT = 1280;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Transformer activeTransformer;
    private PluginCall activeCall;
    private File activeTempFile;
    private Runnable progressRunnable;
    private boolean activeCancelled;

    private File montagesDir() {
        File dir = new File(getContext().getFilesDir(), MONTAGES_DIR_NAME);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static String sanitizeFileName(String raw) {
        String base = raw == null ? "" : new File(raw).getName();
        String cleaned = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            cleaned = "montage-" + System.currentTimeMillis() + ".mp4";
        }
        if (!cleaned.endsWith(".mp4")) {
            cleaned = cleaned + ".mp4";
        }
        return cleaned;
    }

    private File resolveMontageFile(String filePath) throws IOException {
        if (filePath == null || filePath.trim().isEmpty()) {
            return null;
        }
        File dir = montagesDir();
        String fileName = new File(filePath).getName();
        File candidate = new File(dir, fileName);
        String dirCanonical = dir.getCanonicalPath() + File.separator;
        if (!candidate.getCanonicalPath().startsWith(dirCanonical)) {
            return null;
        }
        return candidate;
    }

    private void setKeepScreenOn(boolean keepOn) {
        Activity activity = getActivity();
        if (activity == null || activity.getWindow() == null) return;
        if (keepOn) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void stopProgressPolling() {
        if (progressRunnable != null) {
            mainHandler.removeCallbacks(progressRunnable);
            progressRunnable = null;
        }
    }

    private void clearActiveState() {
        stopProgressPolling();
        activeTransformer = null;
        activeCall = null;
        activeTempFile = null;
        activeCancelled = false;
        setKeepScreenOn(false);
    }

    private void emitProgress(double progress) {
        double clamped = Math.min(1.0, Math.max(0.0, progress));
        JSObject payload = new JSObject();
        payload.put("progress", clamped);
        notifyListeners("montageProgress", payload);
    }

    @PluginMethod
    public void encodeMontage(PluginCall call) {
        JSArray rawPaths = call.getArray("inputPaths");
        if (rawPaths == null || rawPaths.length() == 0) {
            call.reject("Ei koodattavia videotiedostoja.");
            return;
        }

        List<Uri> inputUris = new ArrayList<>();
        for (int i = 0; i < rawPaths.length(); i++) {
            try {
                String path = rawPaths.getString(i);
                if (path == null || path.trim().isEmpty()) continue;
                Uri uri = path.startsWith("file://") || path.startsWith("content://")
                    ? Uri.parse(path)
                    : Uri.fromFile(new File(path));
                inputUris.add(uri);
            } catch (JSONException ignored) {
                // Skip invalid entry.
            }
        }
        if (inputUris.isEmpty()) {
            call.reject("Ei kelvollisia videotiedostoja koodaukseen.");
            return;
        }

        String outputFileName = sanitizeFileName(call.getString("outputFileName"));
        int width = Math.max(160, call.getInt("width", DEFAULT_WIDTH));
        int height = Math.max(160, call.getInt("height", DEFAULT_HEIGHT));

        mainHandler.post(() -> startEncodingOnMainThread(call, inputUris, outputFileName, width, height));
    }

    private void startEncodingOnMainThread(
        PluginCall call,
        List<Uri> inputUris,
        String outputFileName,
        int width,
        int height
    ) {
        if (activeTransformer != null) {
            call.reject("Toinen kooste on jo työn alla.");
            return;
        }

        File dir = montagesDir();
        File finalFile = new File(dir, outputFileName);
        File tempFile = new File(dir, outputFileName + ".tmp.mp4");
        if (tempFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
        }

        List<Effect> videoEffects = Collections.singletonList(
            Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT)
        );
        Effects effects = new Effects(Collections.emptyList(), videoEffects);

        List<EditedMediaItem> editedItems = new ArrayList<>();
        for (Uri uri : inputUris) {
            MediaItem mediaItem = MediaItem.fromUri(uri);
            EditedMediaItem edited = new EditedMediaItem.Builder(mediaItem)
                .setEffects(effects)
                .build();
            editedItems.add(edited);
        }

        EditedMediaItemSequence sequence = new EditedMediaItemSequence(editedItems);
        Composition composition = new Composition.Builder(Collections.singletonList(sequence))
            .experimentalSetForceAudioTrack(true)
            .build();

        Context context = getContext();
        activeCall = call;
        activeTempFile = tempFile;
        activeCancelled = false;
        setKeepScreenOn(true);

        Transformer transformer = new Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(
                new Transformer.Listener() {
                    @Override
                    public void onCompleted(@NonNull Composition comp, @NonNull ExportResult exportResult) {
                        if (activeCancelled || activeCall != call) {
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                            return;
                        }
                        stopProgressPolling();
                        if (finalFile.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            finalFile.delete();
                        }
                        boolean renamed = tempFile.renameTo(finalFile);
                        if (!renamed || !finalFile.exists() || finalFile.length() == 0L) {
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                            PluginCall pendingCall = activeCall;
                            clearActiveState();
                            if (pendingCall != null) {
                                pendingCall.reject("Valmiin koostetiedoston tallennus epäonnistui.");
                            }
                            return;
                        }

                        emitProgress(1.0);
                        JSObject result = new JSObject();
                        result.put("filePath", MONTAGES_DIR_NAME + "/" + outputFileName);
                        result.put("uri", Uri.fromFile(finalFile).toString());
                        result.put("sizeBytes", finalFile.length());
                        result.put("mimeType", "video/mp4");

                        PluginCall pendingCall = activeCall;
                        clearActiveState();
                        if (pendingCall != null) {
                            pendingCall.resolve(result);
                        }
                    }

                    @Override
                    public void onError(
                        @NonNull Composition comp,
                        @NonNull ExportResult exportResult,
                        @NonNull ExportException exportException
                    ) {
                        //noinspection ResultOfMethodCallIgnored
                        tempFile.delete();
                        if (activeCancelled || activeCall != call) {
                            return;
                        }
                        PluginCall pendingCall = activeCall;
                        clearActiveState();
                        if (pendingCall != null) {
                            String detail = exportException.getMessage();
                            String message = detail != null && !detail.isEmpty()
                                ? "Koosteen koodaus epäonnistui: " + detail
                                : "Koosteen koodaus epäonnistui.";
                            pendingCall.reject(message, exportException);
                        }
                    }
                }
            )
            .build();

        activeTransformer = transformer;
        try {
            transformer.start(composition, tempFile.getAbsolutePath());
        } catch (Exception error) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
            clearActiveState();
            call.reject("Koosteen koodausta ei voitu käynnistää.", error);
            return;
        }

        ProgressHolder holder = new ProgressHolder();
        progressRunnable = new Runnable() {
            @Override
            public void run() {
                if (activeTransformer != transformer || activeCancelled) return;
                int state = transformer.getProgress(holder);
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    emitProgress(holder.progress / 100.0);
                }
                mainHandler.postDelayed(this, PROGRESS_POLL_MS);
            }
        };
        mainHandler.postDelayed(progressRunnable, PROGRESS_POLL_MS);
    }

    @PluginMethod
    public void cancelMontage(PluginCall call) {
        mainHandler.post(() -> {
            cancelActiveOnMainThread();
            call.resolve();
        });
    }

    private void cancelActiveOnMainThread() {
        if (activeTransformer == null && activeCall == null) {
            return;
        }
        activeCancelled = true;
        stopProgressPolling();
        Transformer transformer = activeTransformer;
        PluginCall pendingCall = activeCall;
        File tempFile = activeTempFile;
        activeTransformer = null;
        activeCall = null;
        activeTempFile = null;
        setKeepScreenOn(false);

        if (transformer != null) {
            try {
                transformer.cancel();
            } catch (Exception ignored) {
                // Best effort cancellation.
            }
        }
        if (tempFile != null && tempFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
        }
        activeCancelled = false;
        if (pendingCall != null) {
            pendingCall.reject("Koosteen luonti peruutettiin.", "CANCELLED");
        }
    }

    @PluginMethod
    public void deleteMontageFile(PluginCall call) {
        String filePath = call.getString("filePath");
        try {
            File file = resolveMontageFile(filePath);
            boolean deleted = file != null && file.exists() && file.delete();
            JSObject result = new JSObject();
            result.put("deleted", deleted);
            call.resolve(result);
        } catch (IOException error) {
            call.reject("Koostetiedoston poistaminen epäonnistui.", error);
        }
    }

    @PluginMethod
    public void getMontageFileUri(PluginCall call) {
        String filePath = call.getString("filePath");
        try {
            File file = resolveMontageFile(filePath);
            boolean exists = file != null && file.exists();
            JSObject result = new JSObject();
            result.put("exists", exists);
            result.put("uri", exists ? Uri.fromFile(file).toString() : JSObject.NULL);
            call.resolve(result);
        } catch (IOException error) {
            call.reject("Koostetiedoston polkua ei voitu lukea.", error);
        }
    }

    @Override
    protected void handleOnDestroy() {
        mainHandler.post(this::cancelActiveOnMainThread);
        super.handleOnDestroy();
    }
}
