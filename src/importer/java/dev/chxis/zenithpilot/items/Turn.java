package dev.chxis.zenithpilot.items;

/** Moves, turns and stretches points. Each step happens inside the ones before it, as in the game. */
record Turn(double[] m) {
    static final Turn NONE = new Turn(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0});

    private Turn then(double... o) {
        double[] r = new double[12];
        for (int row = 0; row < 3; row++) for (int col = 0; col < 4; col++) {
            double sum = col == 3 ? m[row * 4 + 3] : 0;
            for (int k = 0; k < 3; k++) sum += m[row * 4 + k] * o[k * 4 + col];
            r[row * 4 + col] = sum;
        }
        return new Turn(r);
    }

    Turn move(double x, double y, double z) { return then(1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z); }
    Turn scale(double x, double y, double z) { return then(x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0); }

    /** Angles in radians. */
    Turn x(double a) { return then(1, 0, 0, 0, 0, Math.cos(a), -Math.sin(a), 0, 0, Math.sin(a), Math.cos(a), 0); }
    Turn y(double a) { return then(Math.cos(a), 0, Math.sin(a), 0, 0, 1, 0, 0, -Math.sin(a), 0, Math.cos(a), 0); }
    Turn z(double a) { return then(Math.cos(a), -Math.sin(a), 0, 0, Math.sin(a), Math.cos(a), 0, 0, 0, 0, 1, 0); }

    double[] at(double x, double y, double z) {
        double[] r = direction(x, y, z);
        for (int i = 0; i < 3; i++) r[i] += m[i * 4 + 3];
        return r;
    }

    double[] direction(double x, double y, double z) {
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) r[i] = m[i * 4] * x + m[i * 4 + 1] * y + m[i * 4 + 2] * z;
        return r;
    }
}
