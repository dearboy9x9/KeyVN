// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.compat;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.os.Build;

public class ClipboardManagerCompat {

    public static void clearPrimaryClip(ClipboardManager cm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                cm.clearPrimaryClip();
                return;
            } catch (Exception e) {
                // workaround for system-caused crash in https://github.com/HeliBorg/HeliBoard/issues/203
            }
        }
        try {
            cm.setPrimaryClip(ClipData.newPlainText("", ""));
        } catch (Exception ignored) {
            // Ignore OEM/Android background clipboard restrictions safely
        }
    }

    public static long getRawClipTimestamp(ClipData cd) {
        if (cd != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && cd.getDescription() != null) {
            final long timestamp = cd.getDescription().getTimestamp();
            if (timestamp > 0)
                return timestamp;
        }
        return 0L;
    }

    public static Long getClipTimestamp(ClipData cd) {
        final long timestamp = getRawClipTimestamp(cd);
        if (timestamp > 0)
            return timestamp;
        return System.currentTimeMillis();
    }

    public static Boolean getClipSensitivity(final ClipDescription cd) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return cd != null && cd.getExtras() != null && cd.getExtras().getBoolean("android.content.extra.IS_SENSITIVE");
        }
        return null; // can't determine
    }
}
