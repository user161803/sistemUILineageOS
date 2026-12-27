package com.android.systemui.statusbar.notification;

import android.view.View;

import de.robv.android.xposed.XposedBridge;

/** Imitación: los muelles con los que SystemUI mueve las notificaciones. */
public final class PhysicsPropertyAnimator {
    public static final class Companion {
        public static void setProperty(View view, Object property, float value, Object properties,
                boolean animated, Object listener, Float velocity) {
            XposedBridge.call(Companion.class, "setProperty", null, () -> {
                if (animated) {
                    PhysicsPropertyAnimatorKt.obtainPropertyData(view, property).animator =
                            new SpringAnimation();
                }
                return null;
            }, view, property, value, properties, animated, listener, velocity);
        }
    }

    public static final class SpringAnimation {
        private final SpringForce spring = new SpringForce();

        public SpringForce getSpring() {
            return spring;
        }
    }

    public static final class SpringForce {
        public float stiffness = 380f;
        public float damping = 0.68f;

        public SpringForce setStiffness(float value) {
            stiffness = value;
            return this;
        }

        public SpringForce setDampingRatio(float value) {
            damping = value;
            return this;
        }
    }
}
