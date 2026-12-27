package dev.sysuitweaks.pill;

/** Cómo se colocan las tarjetas de las apps recientes. La de en medio siempre está donde la pone el launcher. */
public enum CardLayout {
    /** Una al lado de otra, como vienen. */
    STOCK,
    /** Las de los lados, más pequeñas y a la misma distancia. */
    SMALLER,
    /** Las de antes, amontonadas debajo; la última pasa por encima. */
    STACK,
    /** Alrededor de una rueda muy grande. */
    WHEEL;

    /** En el montón cada una asoma la mitad que la anterior. */
    private static final float CLOSER = 0.5f;
    private static final float DEEPER = 0.06f;
    private static final float DEEPEST = 0.24f;
    private static final float UNDER = 0.22f;
    /** A partir de aquí ya no se ve nada de ellas. */
    private static final float BURIED = 3.6f;
    private static final float FADES = 0.6f;
    /** Cuánto antes de estar escondidas del todo dejan de verse. */
    private static final float SOON = 2.5f;
    /** Las esquinas de una girada sobresalen: para irse tiene que ir un poco más lejos. */
    private static final float FARTHER = 0.2f;
    private static final float WIDEST = -0.3f;

    /** Lo que se le añade a una tarjeta en su sitio, además de lo que haga el launcher. */
    public static final class Place {
        /**
         * Lo que hace el launcher al llegar y al irse: empujarlas hacia fuera. Cuánto, 0..1 o algo menos de 0
         * si rebota, y los px que ya ha movido esta.
         */
        public float gone;
        public float slide;
        /** Si es una de las que acompañan a la app que lleva el dedo, que es la que no se mueve. */
        public boolean beside;

        /** En px, desde donde la pone el launcher. */
        public float x;
        public float y;
        public float scale;
        /** En grados. */
        public float turn;
        /** Cuál va encima de cuál. */
        public float order;
        /** Cuánto la oscurecen las que tiene encima, 0..1. */
        public float shade;
        /** Cuánto se ve, 0..1. */
        public float seen;

        private void reset() {
            x = y = turn = order = shade = 0f;
            scale = seen = 1f;
        }

        /** Entre donde la pone el launcher y su sitio: 0..1, o un poco más si rebota. */
        void soften(float part) {
            x *= part;
            y *= part;
            turn *= part;
            shade *= Math.max(0f, Math.min(1f, part));
            scale = 1f + (scale - 1f) * part;
            seen = Math.max(0f, Math.min(1f, 1f + (seen - 1f) * part));
        }
    }

    /**
     * @param away a cuántas tarjetas está de la de en medio; negativo hacia las de antes
     * @param step de una tarjeta a la siguiente, en px
     * @param amount 0..1
     * @param before hacia dónde quedan las de antes: -1 a la izquierda, 1 a la derecha
     * @param part cuánto se nota, 0..1
     */
    public void place(float away, float width, float height, float step, float amount, int before,
            float part, Place out) {
        out.reset();
        float far = Math.abs(away);
        // Hacia las nuevas, y hacia las de antes.
        float side = away < 0f ? before : -before;
        float gone = Math.max(WIDEST, Math.min(1f, out.gone));
        if (this != STOCK && out.beside) out.seen = Math.min(1f, SOON * (1f - gone));
        switch (this) {
            case SMALLER -> {
                float least = 0.08f + 0.34f * amount;
                float less = least * Math.min(1f, far);
                out.scale = 1f - less;
                // Lo que han encogido ella y las que hay en medio.
                out.x = -side * width * (less / 2f + least * Math.max(0f, far - 1f));
            }
            case STACK -> {
                float peek = width * (0.06f + 0.2f * amount);
                float first = peek * (float) Math.log(1f / CLOSER) / (1f - CLOSER) / step;
                out.order = away;
                if (away < 0f) {
                    // Al irse se juntan, y al llegar salen de debajo de la de encima.
                    float shown = peek * (1f - (float) Math.pow(CLOSER, far)) / (1f - CLOSER) * (1f - gone);
                    out.x = side * (shown - far * step);
                    // La de encima la lleva el dedo: de ahí no las saca el launcher.
                    if (out.beside) out.x -= out.slide;
                    out.scale = 1f - Math.min(DEEPEST, DEEPER * far);
                    out.shade = UNDER * Math.min(1.6f, far);
                    out.seen *= Math.max(0f, Math.min(1f, (BURIED - far) / FADES));
                } else if (away < 1f) {
                    // Sale igual de despacio que entran las de debajo, y acaba a su paso.
                    out.x = side * step * (far * (first + (1f - first) * far) - far);
                }
            }
            case WHEEL -> {
                float tilt = 2f + 6f * amount;
                float least = 0.06f + 0.14f * amount;
                float near = Math.min(1f, far);
                double angle = Math.toRadians(tilt);
                out.scale = 1f - least * near;
                // Lo justo para que no toque a la de en medio.
                float beside = width / 2f + (1f - least) * (width / 2f * (float) Math.cos(angle)
                        + height / 2f * (float) Math.sin(angle)) + (step - width) / 2f;
                float across = Math.min(step, beside) * far;
                float radius = Math.min(step, beside) / (float) Math.sin(angle);
                out.x = side * (across - far * step) + FARTHER * out.slide;
                // Entran y salen rodando.
                float rolled = -before * away + out.slide / step;
                float along = Math.min(step, beside) * rolled;
                out.y = along * along / (2f * radius);
                out.turn = tilt * Math.max(-2f, Math.min(2f, rolled));
            }
            case STOCK -> { }
        }
        if (part != 1f) out.soften(part);
    }
}
