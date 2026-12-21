package in.premangshu.spenddiary;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;

// The Android document picker grants access only to the destination the user chose.
// Keep large exports out of the Activity's saved state by sending bytes after the picker returns.
@CapacitorPlugin(name = "DiaryDocuments")
public final class DocumentsPlugin extends Plugin {
    private OutputStream output;
    private boolean picking;

    @PluginMethod
    public synchronized void create(PluginCall call) {
        if (picking || output != null) {
            call.reject("Another export is in progress");
            return;
        }
        String name = call.getString("name", "");
        if (!name.matches("SpendDiary_([0-9]{4}-[0-9]{2}\\.xlsx|backup_[0-9]{4}-[0-9]{2}-[0-9]{2}\\.json)")) {
            call.reject("Invalid filename");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(name.endsWith(".json") ? "application/json" :
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            .putExtra(Intent.EXTRA_TITLE, name);
        picking = true;
        try {
            startActivityForResult(call, intent, "onDestination");
        } catch (RuntimeException error) {
            picking = false;
            call.reject("Document picker unavailable", error);
        }
    }

    @ActivityCallback
    private void onDestination(PluginCall call, ActivityResult result) {
        bridge.execute(() -> open(call, result));
    }

    private synchronized void open(PluginCall call, ActivityResult result) {
        picking = false;
        if (call == null) return;
        Uri uri = result.getData() == null ? null : result.getData().getData();
        JSObject response = new JSObject();
        if (result.getResultCode() != Activity.RESULT_OK || uri == null) {
            response.put("cancelled", true);
            call.resolve(response);
            return;
        }
        try {
            OutputStream stream = getContext().getContentResolver().openOutputStream(uri, "wt");
            if (stream == null) throw new IOException("No output stream");
            output = new BufferedOutputStream(stream);
            response.put("cancelled", false);
            call.resolve(response);
        } catch (IOException | RuntimeException error) {
            call.reject("Cannot open destination", error);
        }
    }

    @PluginMethod
    public synchronized void write(PluginCall call) {
        if (output == null) {
            call.reject("No destination");
            return;
        }
        try {
            output.write(Base64.decode(call.getString("data", ""), Base64.DEFAULT));
            call.resolve();
        } catch (IOException | RuntimeException error) {
            call.reject("Cannot save file", error);
        }
    }

    @PluginMethod
    public synchronized void finish(PluginCall call) {
        try {
            if (output != null) output.close();
            call.resolve();
        } catch (IOException error) {
            call.reject("Cannot finish export", error);
        } finally {
            output = null;
        }
    }

    @Override
    protected synchronized void handleOnDestroy() {
        try {
            if (output != null) output.close();
        } catch (IOException ignored) {
            // No active caller remains during teardown.
        } finally {
            output = null;
        }
    }
}
