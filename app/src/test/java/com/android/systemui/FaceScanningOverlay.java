package com.android.systemui;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el aro que SystemUI dibuja alrededor de la cámara mientras busca la cara. */
public final class FaceScanningOverlay {
    /** El permiso que piden las apps, con la huella o con la cara. */
    public static final class AuthController {
        public boolean showing;

        public boolean isShowing() {
            return showing;
        }
    }

    public final AuthController authController = new AuthController();
    public boolean showScanningAnim;

    public void enableShowProtection(boolean show) {
        Object[] args = {show};
        XposedBridge.call(FaceScanningOverlay.class, "enableShowProtection", this, () -> {
            showScanningAnim = (boolean) args[0];
            return null;
        }, args);
    }
}
