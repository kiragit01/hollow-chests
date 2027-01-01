package chest3d;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Rigid bodies made of boxes, in a world of fixed boxes: what lies in a chest. Small on purpose: boxes only, a few
 * dozen bodies, every pair tried. Bodies fall, lie on and against each other and the fixed boxes with friction, and go
 * to sleep when they have come to rest; one may be driven to a place and a turn (the item in the hand) with a limited
 * pull, so that it pushes what is in its way and does not blast it off.
 * Each step: speeds from gravity and the drive, contacts found (box against box by the separating axes, a face's
 * contact clipped to the other face), speeds corrected at the contacts (sequential impulses with friction), overlap
 * taken out by speeds of its own that are not kept (split impulses), places moved on.
 */
final class Rigid {
    static final double GRAVITY = 14;
    /** The longest step: a frame is done in as many as it takes. */
    private static final double STEP = 1 / 240.0;
    private static final int ITERATIONS = 10;
    private static final int PUSH_ITERATIONS = 5;
    /** Overlap left alone (lying bodies stay in contact), the part of the rest taken out a step, and how fast at most. */
    private static final double SLOP = 0.001;
    private static final double PUSH = 0.25;
    private static final double PUSH_SPEED = 1.2;
    static final double FRICTION = 0.7;
    private static final double BOUNCE = 0.2;
    private static final double BOUNCE_FROM = 0.7;
    private static final double MAX_SPEED = 7, MAX_SPIN = 30;
    /** Slower than this for {@link #SLEEP_AFTER} seconds, a body sleeps; one in touch with a body faster than WAKE wakes. */
    private static final double SLEEP_SPEED = 0.05, SLEEP_SPIN = 0.6, SLEEP_AFTER = 0.5, WAKE = 0.12;
    /** The drive: how fast for a distance (and a turn) to go, the most speed free and while touching another body, the most pull. */
    private static final double DRIVE = 16;
    private static final double DRIVE_SPEED = 3.5;
    private static final double DRIVE_SPEED_TOUCHING = 0.45;
    private static final double DRIVE_ACCEL = 200;
    private static final double TURN = 14, TURN_SPEED = 9, TURN_ACCEL = 220;

    /** A box of a body: middle, axes (columns) and half sizes in the body's frame; {@code wc}, {@code ax}: in the world. */
    static final class Box {
        final Vector3d c = new Vector3d(), h = new Vector3d(), wc = new Vector3d();
        final Matrix3d r = new Matrix3d();
        final Vector3d[] ax = {new Vector3d(), new Vector3d(), new Vector3d()};

        Box(Vector3d c, Matrix3d r, Vector3d h) {
            this.c.set(c);
            this.r.set(r);
            this.h.set(h);
        }

        /** A box along the frame's axes. */
        Box(double cx, double cy, double cz, double hx, double hy, double hz) {
            this(new Vector3d(cx, cy, cz), new Matrix3d(), new Vector3d(hx, hy, hz));
        }
    }

    static final class Body {
        /** Its middle of mass, speed, and turning speed (about the world's axes, radians a second). */
        final Vector3d pos = new Vector3d(), vel = new Vector3d(), spin = new Vector3d();
        final Quaterniond rot = new Quaterniond();
        final Box[] boxes;
        /** Where the middle of mass is in the frame the boxes were given in. */
        final Vector3d com = new Vector3d();
        final boolean fixed;
        /** A fixed body that only {@link #kept} bodies meet: what keeps lying items in, where a thrown one gets out. */
        boolean keeper;
        boolean kept = true;
        /** Touches nothing. */
        boolean ghost;
        /** How it grips what it touches; of two in touch the lesser counts. */
        double friction = FRICTION;
        boolean asleep;
        /** Driven there (and to {@link #goalRot}) in place of falling. */
        @Nullable Vector3d goal;
        final Quaterniond goalRot = new Quaterniond();
        /** Not met until the two are apart: a body that came to be where this one is. */
        @Nullable Body ignore;
        /**
         * On its way out from among the others (the item taken out from under a heap): it meets no loose body until
         * it is clear of them all. They are woken, and come down where it was.
         */
        boolean passing;
        private boolean met;
        /** Set by a step: it was in touch with another loose body. */
        boolean touching;
        private int index;
        double radius;
        private double invMass, calm, fresh;
        private final Matrix3d invInertiaBody = new Matrix3d(), invInertia = new Matrix3d(), m = new Matrix3d();
        private final Vector3d push = new Vector3d(), twist = new Vector3d();

        /** A loose body of these boxes; {@code mass}: its mass, whatever its size (see the caller). */
        Body(List<Box> boxes, double mass) {
            this.boxes = boxes.toArray(new Box[0]);
            fixed = false;
            double volume = 0;
            for (Box b : this.boxes) {
                double v = b.h.x * b.h.y * b.h.z;
                volume += v;
                com.fma(v, b.c);
            }
            com.div(volume);
            Matrix3d inertia = new Matrix3d().zero();
            for (Box b : this.boxes) {
                b.c.sub(com);
                double part = mass * b.h.x * b.h.y * b.h.z / volume;
                Matrix3d own = new Matrix3d().zero();
                own.m00 = part / 3 * (b.h.y * b.h.y + b.h.z * b.h.z);
                own.m11 = part / 3 * (b.h.x * b.h.x + b.h.z * b.h.z);
                own.m22 = part / 3 * (b.h.x * b.h.x + b.h.y * b.h.y);
                Matrix3d turned = new Matrix3d(b.r).mul(own).mul(new Matrix3d(b.r).transpose());
                double d2 = b.c.lengthSquared();
                turned.m00 += part * (d2 - b.c.x * b.c.x);
                turned.m11 += part * (d2 - b.c.y * b.c.y);
                turned.m22 += part * (d2 - b.c.z * b.c.z);
                turned.m01 -= part * b.c.x * b.c.y;
                turned.m10 -= part * b.c.x * b.c.y;
                turned.m02 -= part * b.c.x * b.c.z;
                turned.m20 -= part * b.c.x * b.c.z;
                turned.m12 -= part * b.c.y * b.c.z;
                turned.m21 -= part * b.c.y * b.c.z;
                inertia.add(turned);
                radius = Math.max(radius, b.c.length() + b.h.length());
            }
            // Thin and small things turn too easily for the steps taken: as if no part were nearer its middle than this.
            double least = mass * 0.03 * 0.03;
            inertia.m00 += least;
            inertia.m11 += least;
            inertia.m22 += least;
            invMass = 1 / mass;
            inertia.invert(invInertiaBody);
            place();
        }

        /** A fixed body: the boxes are in the world, and stay. */
        Body(List<Box> boxes) {
            this.boxes = boxes.toArray(new Box[0]);
            fixed = true;
            asleep = true;
            place();
        }

        /** The boxes to where the body is. */
        void place() {
            m.set(rot);
            for (Box b : boxes) {
                m.transform(b.c, b.wc).add(pos);
                for (int k = 0; k < 3; k++) m.transform(b.r.getColumn(k, b.ax[k]));
            }
            if (!fixed) m.mul(invInertiaBody, invInertia).mul(new Matrix3d(m).transpose());
        }

        /** Awake; woken from sleep, it wakes what sleeps against it in turn, for a moment: a heap wakes as one. */
        void wake() {
            if (fixed) return;
            if (asleep) fresh = 0.1;
            asleep = false;
            calm = 0;
        }

        /** Lies still for the others: fixed or asleep. */
        private boolean still() {
            return fixed || asleep;
        }

        private boolean lively() {
            return !still() && (goal != null || fresh > 0 || vel.lengthSquared() > WAKE * WAKE || spin.lengthSquared() > 4 * SLEEP_SPIN * SLEEP_SPIN);
        }

        /** The speed of the body's point at {@code r} from its middle, along {@code n}. */
        private double speedAt(double rx, double ry, double rz, double nx, double ny, double nz) {
            return (vel.x + spin.y * rz - spin.z * ry) * nx + (vel.y + spin.z * rx - spin.x * rz) * ny + (vel.z + spin.x * ry - spin.y * rx) * nz;
        }

        private double pushAt(double rx, double ry, double rz, double nx, double ny, double nz) {
            return (push.x + twist.y * rz - twist.z * ry) * nx + (push.y + twist.z * rx - twist.x * rz) * ny + (push.z + twist.x * ry - twist.y * rx) * nz;
        }

        /** An impulse {@code j} along {@code n} at {@code r}: to the speeds, or to the speeds that take overlap out. */
        private void hit(Vector3d v, Vector3d w, double rx, double ry, double rz, double nx, double ny, double nz, double j) {
            if (still()) return;
            v.add(nx * j * invMass, ny * j * invMass, nz * j * invMass);
            double tx = (ry * nz - rz * ny) * j, ty = (rz * nx - rx * nz) * j, tz = (rx * ny - ry * nx) * j;
            w.add(invInertia.m00 * tx + invInertia.m10 * ty + invInertia.m20 * tz, invInertia.m01 * tx + invInertia.m11 * ty + invInertia.m21 * tz,
                    invInertia.m02 * tx + invInertia.m12 * ty + invInertia.m22 * tz);
        }

        /** How little the point at {@code r} gives way to a push along {@code n} (the inverse of its mass there). */
        private double give(double rx, double ry, double rz, double nx, double ny, double nz) {
            if (still()) return 0;
            double tx = ry * nz - rz * ny, ty = rz * nx - rx * nz, tz = rx * ny - ry * nx;
            double ix = invInertia.m00 * tx + invInertia.m10 * ty + invInertia.m20 * tz, iy = invInertia.m01 * tx + invInertia.m11 * ty + invInertia.m21 * tz,
                    iz = invInertia.m02 * tx + invInertia.m12 * ty + invInertia.m22 * tz;
            return invMass + tx * ix + ty * iy + tz * iz;
        }

        /** The lowest and the highest its boxes reach, in the world. */
        double low() {
            double low = Double.MAX_VALUE;
            for (Box b : boxes) low = Math.min(low, b.wc.y - reach(b, 0, 1, 0));
            return low;
        }

        /** How far from its middle of mass it would reach along a direction, were it turned as {@code q}. */
        double extent(Quaterniond q, double nx, double ny, double nz) {
            Matrix3d t = new Matrix3d().set(q);
            Vector3d v = new Vector3d();
            double far = -Double.MAX_VALUE;
            for (Box b : boxes) {
                t.transform(b.c, v);
                double d = v.x * nx + v.y * ny + v.z * nz;
                for (int k = 0; k < 3; k++) {
                    t.transform(b.r.getColumn(k, v));
                    d += b.h.get(k) * Math.abs(v.x * nx + v.y * ny + v.z * nz);
                }
                far = Math.max(far, d);
            }
            return far;
        }

        double high() {
            double high = -Double.MAX_VALUE;
            for (Box b : boxes) high = Math.max(high, b.wc.y + reach(b, 0, 1, 0));
            return high;
        }
    }

    /**
     * The nearest turn that leaves a body square to the world: each of its axes along one of the world's (flat, on a
     * side or on an end, and not askew to the walls).
     */
    static Quaterniond straight(Quaterniond q) {
        Matrix3d m = new Matrix3d().set(q);
        // the body's axis that is nearest a world axis goes there, then the nearer of the two left; the third follows
        int c0 = 0, r0 = 0, c1 = -1, r1 = -1;
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                if (Math.abs(m.get(c, r)) > Math.abs(m.get(c0, r0))) {
                    c0 = c;
                    r0 = r;
                }
            }
        }
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                if (c != c0 && r != r0 && (c1 < 0 || Math.abs(m.get(c, r)) > Math.abs(m.get(c1, r1)))) {
                    c1 = c;
                    r1 = r;
                }
            }
        }
        Vector3d[] axes = new Vector3d[3];
        axes[c0] = new Vector3d().setComponent(r0, Math.signum(m.get(c0, r0)));
        axes[c1] = new Vector3d().setComponent(r1, Math.signum(m.get(c1, r1)));
        int c2 = 3 - c0 - c1;
        axes[c2] = axes[(c2 + 1) % 3].cross(axes[(c2 + 2) % 3], new Vector3d()); // right-handed: x = y cross z, and round
        return new Quaterniond().setFromNormalized(new Matrix3d(axes[0], axes[1], axes[2]));
    }

    /** How far a box reaches from its middle along a direction. */
    static double reach(Box b, double nx, double ny, double nz) {
        return b.h.x * Math.abs(b.ax[0].x * nx + b.ax[0].y * ny + b.ax[0].z * nz) + b.h.y * Math.abs(b.ax[1].x * nx + b.ax[1].y * ny + b.ax[1].z * nz)
                + b.h.z * Math.abs(b.ax[2].x * nx + b.ax[2].y * ny + b.ax[2].z * nz);
    }

    private static final class Contact {
        Body a, b;
        /** From a to b. */
        double nx, ny, nz, depth;
        double rax, ray, raz, rbx, rby, rbz;
        double t1x, t1y, t1z, t2x, t2y, t2z;
        double massN, massT1, massT2, jn, jt1, jt2, jp, wanted, bounce;
        /** Where it is, and the two bodies' places in the list: to find it again the next step. */
        double px, py, pz;
        int ia, ib;
    }

    final List<Body> bodies = new ArrayList<>();
    /** This step's contacts and the last one's: a contact found again starts from what it took to hold it (a pile would sink otherwise). */
    private List<Contact> contacts = new ArrayList<>(), old = new ArrayList<>();
    private int count, oldCount, from, to;
    /** The deepest any two bodies were in each other at the last step's contacts. */
    double deepest;

    void add(Body b) {
        if (!bodies.contains(b)) bodies.add(b);
        b.place();
    }

    /** Takes a body out; what lay on it has to find out. */
    void remove(Body b) {
        if (bodies.remove(b)) wakeAll();
    }

    /** One of the loose bodies that this one is in, where it is; null: it has its room. */
    @Nullable
    Body in(Body a) {
        int before = count;
        from = to = 0;
        for (Body b : bodies) {
            if (b == a || b == a.ignore || b.fixed || b.ghost || a.pos.distanceSquared(b.pos) > (a.radius + b.radius) * (a.radius + b.radius)) continue;
            for (Box p : a.boxes) for (Box q : b.boxes) boxes(a, p, b, q, 0);
            boolean met = count > before;
            count = before; // no contact of a step's
            if (met) return b;
        }
        return null;
    }

    void wakeAll() {
        for (Body b : bodies) b.wake();
    }

    /** Moves everything on by {@code dt} seconds. */
    void step(double dt) {
        if (dt <= 0) return;
        int n = Math.max(1, (int) Math.ceil(dt / STEP));
        for (int i = 0; i < n; i++) substep(dt / n);
    }

    private void substep(double h) {
        for (Body b : bodies) {
            if (b.still()) continue;
            b.fresh -= h;
            if (b.goal != null) drive(b, h);
            else if (!b.ghost) b.vel.y -= GRAVITY * h;
            // the air: a little off the speed, more off the turning
            b.vel.mul(1 - 0.4 * h);
            b.spin.mul(1 - 2.5 * h);
            b.push.zero();
            b.twist.zero();
        }
        collide();
        for (int k = 0; k < count; k++) prepare(contacts.get(k), h);
        for (int k = 0; k < count; k++) warm(contacts.get(k));
        // From the last to the first: those with the fixed bodies (the first in the list) last, they have the last word.
        for (int it = 0; it < ITERATIONS; it++) for (int k = count - 1; k >= 0; k--) solve(contacts.get(k));
        for (int it = 0; it < PUSH_ITERATIONS; it++) for (int k = count - 1; k >= 0; k--) apart(contacts.get(k));
        for (Body b : bodies) {
            if (b.still()) continue;
            double v = b.vel.length(), w = b.spin.length();
            if (v > MAX_SPEED) b.vel.mul(MAX_SPEED / v);
            if (w > MAX_SPIN) b.spin.mul(MAX_SPIN / w);
            b.pos.fma(h, b.vel).fma(h, b.push);
            double wx = b.spin.x + b.twist.x, wy = b.spin.y + b.twist.y, wz = b.spin.z + b.twist.z, angle = Math.sqrt(wx * wx + wy * wy + wz * wz) * h;
            if (angle > 1e-9) b.rot.premul(new Quaterniond().fromAxisAngleRad(wx * h / angle, wy * h / angle, wz * h / angle, angle)).normalize();
            b.place();
            if (b.goal != null || v > SLEEP_SPEED || w > SLEEP_SPIN) b.calm = 0;
            else if ((b.calm += h) > SLEEP_AFTER) {
                b.asleep = true;
                b.vel.zero();
                b.spin.zero();
            }
        }
    }

    private static void drive(Body b, double h) {
        double most = b.touching ? DRIVE_SPEED_TOUCHING : DRIVE_SPEED;
        Vector3d want = new Vector3d(b.goal).sub(b.pos).mul(DRIVE);
        if (want.length() > most) want.normalize(most);
        want.sub(b.vel);
        if (want.length() > DRIVE_ACCEL * h) want.normalize(DRIVE_ACCEL * h);
        b.vel.add(want);
        // the turn still to make, as an axis times its angle
        Quaterniond q = new Quaterniond(b.goalRot).mul(new Quaterniond(b.rot).conjugate());
        if (q.w < 0) q.set(-q.x, -q.y, -q.z, -q.w);
        double s = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z), angle = 2 * Math.atan2(s, q.w);
        Vector3d turn = s < 1e-9 ? new Vector3d() : new Vector3d(q.x, q.y, q.z).mul(angle / s * TURN);
        if (turn.length() > TURN_SPEED) turn.normalize(TURN_SPEED);
        turn.sub(b.spin);
        if (turn.length() > TURN_ACCEL * h) turn.normalize(TURN_ACCEL * h);
        b.spin.add(turn);
    }

    // ---- contacts

    private void collide() {
        List<Contact> swap = old;
        old = contacts;
        contacts = swap;
        oldCount = count;
        count = 0;
        deepest = 0;
        int cursor = 0;
        for (int i = 0; i < bodies.size(); i++) {
            bodies.get(i).touching = bodies.get(i).met = false;
            bodies.get(i).index = i;
        }
        for (int i = 0; i < bodies.size(); i++) {
            Body a = bodies.get(i);
            if (a.ghost) continue;
            for (int j = i + 1; j < bodies.size(); j++) {
                Body b = bodies.get(j);
                // the last step's contacts are in this order too
                while (cursor < oldCount && (old.get(cursor).ia < i || old.get(cursor).ia == i && old.get(cursor).ib < j)) cursor++;
                from = to = cursor;
                while (to < oldCount && old.get(to).ia == i && old.get(to).ib == j) to++;
                if (b.ghost || a.still() && b.still()) continue;
                if (a.fixed && a.keeper && !b.kept || b.fixed && b.keeper && !a.kept) continue;
                boolean loose = !a.fixed && !b.fixed;
                if (loose && a.pos.distanceSquared(b.pos) > (a.radius + b.radius) * (a.radius + b.radius)) {
                    if (a.ignore == b) a.ignore = null;
                    if (b.ignore == a) b.ignore = null;
                    continue;
                }
                int before = count;
                // one on its way out is clear of another only with a little room between them: at rest they may not quite touch
                double grow = loose && (a.passing || b.passing) ? 0.006 : 0;
                for (Box p : a.boxes) for (Box q : b.boxes) boxes(a, p, b, q, grow);
                if (a.ignore == b || b.ignore == a) { // born in each other: they pass until they are apart
                    if (count == before) {
                        if (a.ignore == b) a.ignore = null;
                        if (b.ignore == a) b.ignore = null;
                    }
                    count = before;
                    continue;
                }
                if (count == before) continue;
                if (a.asleep && b.lively()) a.wake();
                if (b.asleep && a.lively()) b.wake();
                if (loose && (a.passing || b.passing)) {
                    a.met = b.met = true;
                    count = before;
                } else if (loose) {
                    a.touching = b.touching = true;
                    for (int k = before; k < count; k++) deepest = Math.max(deepest, contacts.get(k).depth);
                }
            }
        }
        for (Body b : bodies) if (!b.met) b.passing = false;
    }

    private final double[][] rm = new double[3][3], ar = new double[3][3];
    private final double[] ta = new double[3], tb = new double[3], ha = new double[3], hb = new double[3];
    private double[][] poly = new double[16][3], clipped = new double[16][3];

    /** The contacts of two boxes, if they overlap: by the axis along which they overlap least. {@code grow}: the first box larger by this. */
    private void boxes(Body bodyA, Box a, Body bodyB, Box b, double grow) {
        double tx = b.wc.x - a.wc.x, ty = b.wc.y - a.wc.y, tz = b.wc.z - a.wc.z;
        for (int i = 0; i < 3; i++) {
            ha[i] = a.h.get(i) + grow;
            hb[i] = b.h.get(i);
        }
        for (int i = 0; i < 3; i++) {
            ta[i] = tx * a.ax[i].x + ty * a.ax[i].y + tz * a.ax[i].z;
            tb[i] = tx * b.ax[i].x + ty * b.ax[i].y + tz * b.ax[i].z;
            for (int j = 0; j < 3; j++) {
                rm[i][j] = a.ax[i].dot(b.ax[j]);
                ar[i][j] = Math.abs(rm[i][j]) + 1e-7;
            }
        }
        // Along a face's normal of either, or along an edge of one crossed with an edge of the other: apart along any, apart.
        double face = -Double.MAX_VALUE;
        int faceOf = -1;
        for (int i = 0; i < 3; i++) {
            double s = Math.abs(ta[i]) - (ha[i] + hb[0] * ar[i][0] + hb[1] * ar[i][1] + hb[2] * ar[i][2]);
            if (s > 0) return;
            if (s > face) {
                face = s;
                faceOf = i;
            }
        }
        for (int j = 0; j < 3; j++) {
            double s = Math.abs(tb[j]) - (ha[0] * ar[0][j] + ha[1] * ar[1][j] + ha[2] * ar[2][j] + hb[j]);
            if (s > 0) return;
            if (s > face + 2e-4) { // the first box's face unless the other's is clearly the one: no flipping between them
                face = s;
                faceOf = 3 + j;
            }
        }
        double edge = -Double.MAX_VALUE;
        int ei = -1, ej = -1;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                double l2 = 1 - rm[i][j] * rm[i][j];
                if (l2 < 1e-5) continue; // the two edges run alike: a face's axis says it
                int i1 = (i + 1) % 3, i2 = (i + 2) % 3, j1 = (j + 1) % 3, j2 = (j + 2) % 3;
                double s = (Math.abs(ta[i2] * rm[i1][j] - ta[i1] * rm[i2][j]) - (ha[i1] * ar[i2][j] + ha[i2] * ar[i1][j])
                        - (hb[j1] * ar[i][j2] + hb[j2] * ar[i][j1])) / Math.sqrt(l2);
                if (s > 0) return;
                if (s > edge) {
                    edge = s;
                    ei = i;
                    ej = j;
                }
            }
        }
        if (ei >= 0 && edge > face * 0.9 + 5e-4) {
            edges(bodyA, a, bodyB, b, ei, ej, -edge, tx, ty, tz);
            return;
        }
        boolean first = faceOf < 3;
        Box ref = first ? a : b, inc = first ? b : a;
        int ri = faceOf % 3;
        double[] hr = first ? ha : hb, hi = first ? hb : ha;
        double sign = (first ? ta[ri] : -tb[ri]) >= 0 ? 1 : -1;
        double nx = ref.ax[ri].x * sign, ny = ref.ax[ri].y * sign, nz = ref.ax[ri].z * sign;
        // the other box's face that looks most against the normal, clipped to this face's sides
        int ii = 0;
        double most = 0;
        for (int k = 0; k < 3; k++) {
            double d = Math.abs(nx * inc.ax[k].x + ny * inc.ax[k].y + nz * inc.ax[k].z);
            if (d > most) {
                most = d;
                ii = k;
            }
        }
        Vector3d in = inc.ax[ii], u = inc.ax[(ii + 1) % 3], w = inc.ax[(ii + 2) % 3];
        double side = (nx * in.x + ny * in.y + nz * in.z > 0 ? -1 : 1) * hi[ii], hu = hi[(ii + 1) % 3], hw = hi[(ii + 2) % 3];
        int n = 4;
        for (int k = 0; k < 4; k++) {
            double su = k == 0 || k == 3 ? hu : -hu, sw = k < 2 ? hw : -hw;
            poly[k][0] = inc.wc.x + in.x * side + u.x * su + w.x * sw;
            poly[k][1] = inc.wc.y + in.y * side + u.y * su + w.y * sw;
            poly[k][2] = inc.wc.z + in.z * side + u.z * su + w.z * sw;
        }
        for (int k = 1; k <= 2 && n > 0; k++) {
            Vector3d axis = ref.ax[(ri + k) % 3];
            double half = hr[(ri + k) % 3];
            for (int s = -1; s <= 1 && n > 0; s += 2) {
                int m = 0;
                for (int v = 0; v < n; v++) {
                    double[] p = poly[v], q = poly[(v + 1) % n];
                    double dp = s * ((p[0] - ref.wc.x) * axis.x + (p[1] - ref.wc.y) * axis.y + (p[2] - ref.wc.z) * axis.z) - half;
                    double dq = s * ((q[0] - ref.wc.x) * axis.x + (q[1] - ref.wc.y) * axis.y + (q[2] - ref.wc.z) * axis.z) - half;
                    if (dp <= 0) System.arraycopy(p, 0, clipped[m++], 0, 3);
                    if (dp <= 0 != dq <= 0) {
                        double f = dp / (dp - dq);
                        for (int c = 0; c < 3; c++) clipped[m][c] = p[c] + (q[c] - p[c]) * f;
                        m++;
                    }
                }
                double[][] swap = poly;
                poly = clipped;
                clipped = swap;
                n = m;
            }
        }
        for (int v = 0; v < n; v++) {
            double[] p = poly[v];
            double depth = hr[ri] - ((p[0] - ref.wc.x) * nx + (p[1] - ref.wc.y) * ny + (p[2] - ref.wc.z) * nz);
            if (depth < 0) continue;
            double f = first ? 1 : -1;
            touch(bodyA, bodyB, p[0] + nx * depth / 2, p[1] + ny * depth / 2, p[2] + nz * depth / 2, nx * f, ny * f, nz * f, depth);
        }
    }

    /** An edge of one box against an edge of the other: one contact, between where the two are nearest. */
    private void edges(Body bodyA, Box a, Body bodyB, Box b, int ei, int ej, double depth, double tx, double ty, double tz) {
        Vector3d u = a.ax[ei], v = b.ax[ej];
        double nx = u.y * v.z - u.z * v.y, ny = u.z * v.x - u.x * v.z, nz = u.x * v.y - u.y * v.x, len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nx * tx + ny * ty + nz * tz < 0) len = -len;
        nx /= len;
        ny /= len;
        nz /= len;
        double ax = a.wc.x, ay = a.wc.y, az = a.wc.z, bx = b.wc.x, by = b.wc.y, bz = b.wc.z;
        for (int k = 0; k < 3; k++) {
            if (k != ei) {
                Vector3d e = a.ax[k];
                double s = (nx * e.x + ny * e.y + nz * e.z > 0 ? 1 : -1) * ha[k];
                ax += e.x * s;
                ay += e.y * s;
                az += e.z * s;
            }
            if (k != ej) {
                Vector3d e = b.ax[k];
                double s = (nx * e.x + ny * e.y + nz * e.z > 0 ? -1 : 1) * hb[k];
                bx += e.x * s;
                by += e.y * s;
                bz += e.z * s;
            }
        }
        double wx = ax - bx, wy = ay - by, wz = az - bz, uv = u.dot(v), uw = u.x * wx + u.y * wy + u.z * wz, vw = v.x * wx + v.y * wy + v.z * wz,
                den = 1 - uv * uv;
        double s = Math.max(-ha[ei], Math.min(ha[ei], (uv * vw - uw) / den)), t = Math.max(-hb[ej], Math.min(hb[ej], (vw - uv * uw) / den));
        touch(bodyA, bodyB, (ax + u.x * s + bx + v.x * t) / 2, (ay + u.y * s + by + v.y * t) / 2, (az + u.z * s + bz + v.z * t) / 2, nx, ny, nz, depth);
    }

    private void touch(Body a, Body b, double px, double py, double pz, double nx, double ny, double nz, double depth) {
        if (count == contacts.size()) contacts.add(new Contact());
        Contact c = contacts.get(count++);
        c.a = a;
        c.b = b;
        c.nx = nx;
        c.ny = ny;
        c.nz = nz;
        c.depth = depth;
        c.rax = px - a.pos.x;
        c.ray = py - a.pos.y;
        c.raz = pz - a.pos.z;
        c.rbx = px - b.pos.x;
        c.rby = py - b.pos.y;
        c.rbz = pz - b.pos.z;
        c.px = px;
        c.py = py;
        c.pz = pz;
        c.ia = a.index;
        c.ib = b.index;
        c.jn = c.jt1 = c.jt2 = 0;
        double nearest = 0.012 * 0.012;
        for (int k = from; k < to; k++) {
            Contact o = old.get(k);
            double d = (o.px - px) * (o.px - px) + (o.py - py) * (o.py - py) + (o.pz - pz) * (o.pz - pz);
            if (d >= nearest || o.a != a || o.b != b || o.nx * nx + o.ny * ny + o.nz * nz < 0.95) continue;
            nearest = d;
            c.jn = o.jn;
            c.jt1 = o.jt1;
            c.jt2 = o.jt2;
        }
    }

    private static void prepare(Contact c, double h) {
        Body a = c.a, b = c.b;
        // two directions along the surface
        double ax = Math.abs(c.nx) < 0.57 ? 1 : 0, ay = ax == 0 && Math.abs(c.ny) < 0.57 ? 1 : 0, az = ax == 0 && ay == 0 ? 1 : 0;
        c.t1x = ay * c.nz - az * c.ny;
        c.t1y = az * c.nx - ax * c.nz;
        c.t1z = ax * c.ny - ay * c.nx;
        double len = Math.sqrt(c.t1x * c.t1x + c.t1y * c.t1y + c.t1z * c.t1z);
        c.t1x /= len;
        c.t1y /= len;
        c.t1z /= len;
        c.t2x = c.ny * c.t1z - c.nz * c.t1y;
        c.t2y = c.nz * c.t1x - c.nx * c.t1z;
        c.t2z = c.nx * c.t1y - c.ny * c.t1x;
        c.massN = mass(c, c.nx, c.ny, c.nz);
        c.massT1 = mass(c, c.t1x, c.t1y, c.t1z);
        c.massT2 = mass(c, c.t2x, c.t2y, c.t2z);
        c.jp = 0;
        c.wanted = Math.min(PUSH_SPEED, PUSH * Math.max(0, c.depth - SLOP) / h);
        double closing = b.speedAt(c.rbx, c.rby, c.rbz, c.nx, c.ny, c.nz) - a.speedAt(c.rax, c.ray, c.raz, c.nx, c.ny, c.nz);
        c.bounce = closing < -BOUNCE_FROM ? -BOUNCE * closing : 0;
    }

    /** What held the contact the last step, to start from. After every contact is prepared: this is no speed to bounce from. */
    private static void warm(Contact c) {
        double x = c.nx * c.jn + c.t1x * c.jt1 + c.t2x * c.jt2, y = c.ny * c.jn + c.t1y * c.jt1 + c.t2y * c.jt2, z = c.nz * c.jn + c.t1z * c.jt1 + c.t2z * c.jt2;
        c.a.hit(c.a.vel, c.a.spin, c.rax, c.ray, c.raz, x, y, z, -1);
        c.b.hit(c.b.vel, c.b.spin, c.rbx, c.rby, c.rbz, x, y, z, 1);
    }

    private static double mass(Contact c, double x, double y, double z) {
        double give = c.a.give(c.rax, c.ray, c.raz, x, y, z) + c.b.give(c.rbx, c.rby, c.rbz, x, y, z);
        return give > 0 ? 1 / give : 0;
    }

    /** The speeds at a contact: not into each other, and not along each other while friction holds. */
    private static void solve(Contact c) {
        Body a = c.a, b = c.b;
        double v = b.speedAt(c.rbx, c.rby, c.rbz, c.nx, c.ny, c.nz) - a.speedAt(c.rax, c.ray, c.raz, c.nx, c.ny, c.nz);
        double j = Math.max(0, c.jn + (c.bounce - v) * c.massN) - c.jn;
        c.jn += j;
        a.hit(a.vel, a.spin, c.rax, c.ray, c.raz, c.nx, c.ny, c.nz, -j);
        b.hit(b.vel, b.spin, c.rbx, c.rby, c.rbz, c.nx, c.ny, c.nz, j);
        double grip = Math.min(a.friction, b.friction) * c.jn;
        v = b.speedAt(c.rbx, c.rby, c.rbz, c.t1x, c.t1y, c.t1z) - a.speedAt(c.rax, c.ray, c.raz, c.t1x, c.t1y, c.t1z);
        j = Math.max(-grip, Math.min(grip, c.jt1 - v * c.massT1)) - c.jt1;
        c.jt1 += j;
        a.hit(a.vel, a.spin, c.rax, c.ray, c.raz, c.t1x, c.t1y, c.t1z, -j);
        b.hit(b.vel, b.spin, c.rbx, c.rby, c.rbz, c.t1x, c.t1y, c.t1z, j);
        v = b.speedAt(c.rbx, c.rby, c.rbz, c.t2x, c.t2y, c.t2z) - a.speedAt(c.rax, c.ray, c.raz, c.t2x, c.t2y, c.t2z);
        j = Math.max(-grip, Math.min(grip, c.jt2 - v * c.massT2)) - c.jt2;
        c.jt2 += j;
        a.hit(a.vel, a.spin, c.rax, c.ray, c.raz, c.t2x, c.t2y, c.t2z, -j);
        b.hit(b.vel, b.spin, c.rbx, c.rby, c.rbz, c.t2x, c.t2y, c.t2z, j);
    }

    /** Out of each other: by speeds that last this step only, so that taking the overlap out throws nothing. */
    private static void apart(Contact c) {
        if (c.wanted <= 0) return;
        Body a = c.a, b = c.b;
        double v = b.pushAt(c.rbx, c.rby, c.rbz, c.nx, c.ny, c.nz) - a.pushAt(c.rax, c.ray, c.raz, c.nx, c.ny, c.nz);
        double j = Math.max(0, c.jp + (c.wanted - v) * c.massN) - c.jp;
        c.jp += j;
        a.hit(a.push, a.twist, c.rax, c.ray, c.raz, c.nx, c.ny, c.nz, -j);
        b.hit(b.push, b.twist, c.rbx, c.rby, c.rbz, c.nx, c.ny, c.nz, j);
    }

    // ---- the mouse

    /**
     * How far along the ray (unit direction) it meets the body's boxes, each {@code more} larger and reaching
     * {@code up} higher (thin things are hard to hit; and a pointed at item is lifted); negative: it does not.
     */
    static double ray(Body body, Vector3d o, Vector3d d, double more, double up) {
        double best = -1;
        for (Box b : body.boxes) {
            double near = 0, far = Double.MAX_VALUE;
            // from where it lies up to where it is lifted: lifted, it is still under the mouse that found it
            double ox = o.x - b.wc.x, oy = o.y - b.wc.y - up / 2, oz = o.z - b.wc.z, rise = up / 2;
            for (int k = 0; k < 3 && near <= far; k++) {
                Vector3d a = b.ax[k];
                double at = ox * a.x + oy * a.y + oz * a.z, go = d.x * a.x + d.y * a.y + d.z * a.z, half = b.h.get(k) + more + rise * Math.abs(a.y);
                if (Math.abs(go) < 1e-9) {
                    if (Math.abs(at) > half) far = -1;
                    continue;
                }
                double t1 = (-half - at) / go, t2 = (half - at) / go;
                near = Math.max(near, Math.min(t1, t2));
                far = Math.min(far, Math.max(t1, t2));
            }
            if (near <= far && (best < 0 || near < best)) best = near;
        }
        return best;
    }

    // ---- self-check (the demo's start; or: java -cp <classes>;<joml.jar> chest3d.Rigid)

    /** A chest's inside: a floor and four walls about the origin, 0.875 wide and 0.375 high. */
    static Rigid chest() {
        Rigid w = new Rigid();
        double half = 0.4375, t = 0.3;
        w.add(new Body(List.of(new Box(0, -0.5, 0, half + t, 0.5, half + t), new Box(-half - t / 2, 0.1875, 0, t / 2, 0.1875, half + t),
                new Box(half + t / 2, 0.1875, 0, t / 2, 0.1875, half + t), new Box(0, 0.1875, -half - t / 2, half + t, 0.1875, t / 2),
                new Box(0, 0.1875, half + t / 2, half + t, 0.1875, t / 2))));
        return w;
    }

    static Body drop(Rigid w, double x, double y, double z, double hx, double hy, double hz) {
        Body b = new Body(List.of(new Box(0, 0, 0, hx, hy, hz)), 1);
        b.pos.set(x, y, z);
        w.add(b);
        return b;
    }

    void run(double seconds) {
        for (int i = 0; i < seconds * 60; i++) step(1 / 60.0);
    }

    private static void must(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("rigid bodies: " + what);
    }

    static void selfCheck() {
        // a plate's lowest point: flat, and stood on its edge
        Body plate = new Body(List.of(new Box(0, 0, 0, 0.1, 0.01, 0.1)), 1);
        // (not Quaterniond.rotationX: in JOML 1.10.5 it is a half turn about another axis)
        double flat = plate.extent(new Quaterniond(), 0, -1, 0), edge = plate.extent(new Quaterniond().fromAxisAngleRad(1, 0, 0, Math.PI / 2), 0, -1, 0);
        must(Math.abs(flat - 0.01) < 1e-9 && Math.abs(edge - 0.1) < 1e-9, "a plate reaches " + flat + " down flat, " + edge + " on its edge");

        // the nearest square pose: a little askew is flat, nearly on its end is on its end, past a half turn is a half turn
        Quaterniond askew = new Quaterniond().fromAxisAngleRad(0, 1, 0, 0.2).mul(new Quaterniond().fromAxisAngleRad(1, 0, 0, 0.4));
        double[][] cases = {{1, 0, 0, 80, 90}, {0, 1, 0, 200, 180}, {0, 0, 1, -50, -90}, {0, 1, 0, 40, 0}};
        must(Math.abs(straight(askew).dot(new Quaterniond())) > 1 - 1e-9, "a pose a little askew straightens to " + straight(askew));
        for (double[] c : cases) {
            Quaterniond got = straight(new Quaterniond().fromAxisAngleRad(c[0], c[1], c[2], Math.toRadians(c[3])));
            must(Math.abs(got.dot(new Quaterniond().fromAxisAngleRad(c[0], c[1], c[2], Math.toRadians(c[4])))) > 1 - 1e-9,
                    "a turn by " + c[3] + " degrees straightens to " + got + ", not to " + c[4] + " degrees");
        }

        // a cube dropped on the floor lies on it, asleep
        Rigid w = chest();
        Body cube = drop(w, 0, 0.3, 0, 0.08, 0.08, 0.08);
        w.run(2);
        must(Math.abs(cube.low()) < 0.004 && cube.asleep, "a dropped cube lies at " + cube.low() + ", asleep " + cube.asleep);

        // thin plates dropped onto each other lie as a pile
        w = chest();
        List<Body> plates = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Body p = drop(w, 0.01 * (i % 3), 0.05 + 0.04 * i, 0.012 * (i % 2), 0.08, 0.008, 0.08);
            p.rot.rotateY(i * 0.7);
            plates.add(p);
        }
        w.run(4);
        for (int i = 0; i < 10; i++) {
            Body p = plates.get(i);
            must(p.asleep && Math.abs(p.low() - (0.016 - SLOP) * i) < 0.004 && Math.hypot(p.pos.x, p.pos.z) < 0.06,
                    "plate " + i + " of a pile at " + p.pos + " low " + p.low() + ", asleep " + p.asleep);
        }
        must(w.deepest < 0.004, "plates " + w.deepest + " deep in each other");

        // a tower of cubes stands
        w = chest();
        List<Body> tower = new ArrayList<>();
        for (int i = 0; i < 5; i++) tower.add(drop(w, 0, 0.061 + 0.122 * i, 0, 0.06, 0.06, 0.06));
        w.run(4);
        for (int i = 0; i < 5; i++) {
            Body c = tower.get(i);
            must(c.asleep && Math.abs(c.pos.y - (0.06 + 0.12 * i)) < 0.01 && Math.hypot(c.pos.x, c.pos.z) < 0.01, "cube " + i + " of a tower at " + c.pos);
        }

        // a plank leaned against a wall stays leaned
        w = chest();
        Body plank = drop(w, 0, 0, 0, 0.15, 0.008, 0.03);
        plank.rot.rotateZ(Math.toRadians(62)); // its long side 28 degrees off upright, its top toward +x
        plank.place();
        plank.pos.add(0.4375 - plank.boxes[0].wc.x - reach(plank.boxes[0], 1, 0, 0), -plank.low(), 0);
        plank.place();
        w.run(4);
        must(plank.asleep && plank.high() > 0.24, "a leaned plank's top came down to " + plank.high() + ", asleep " + plank.asleep);

        // a chest full of things comes to rest, all inside
        w = chest();
        List<Body> heap = new ArrayList<>();
        for (int i = 0; i < 27; i++) {
            boolean block = i % 3 == 0;
            Body b = drop(w, -0.3 + 0.12 * (i % 6), 0.1 + 0.3 * (i % 4) + (block ? 0.1 : 0), -0.3 + 0.14 * (i / 6), block ? 0.09 : 0.12, block ? 0.09 : 0.008,
                    block ? 0.09 : i % 2 == 0 ? 0.12 : 0.03);
            b.rot.rotateY(i * 1.3);
            heap.add(b);
        }
        double worst = 0;
        for (int i = 0; i < 6 * 60; i++) {
            w.step(1 / 60.0);
            if (i > 240) worst = Math.max(worst, w.deepest);
        }
        int asleep = 0;
        for (Body b : heap) {
            must(b.low() > -0.005 && Math.abs(b.pos.x) < 0.44 && Math.abs(b.pos.z) < 0.44 && b.high() < 1, "a thing of a heap at " + b.pos);
            if (b.asleep) asleep++;
        }
        must(asleep >= 25 && worst < 0.006, asleep + " of a heap's 27 asleep, " + worst + " deep in each other");

        // pulled out from under a pile by the hand, the pile is not thrown
        w = chest();
        Body under = drop(w, 0, 0.009, 0, 0.1, 0.008, 0.1);
        List<Body> over = new ArrayList<>();
        for (int i = 0; i < 4; i++) over.add(drop(w, 0.02 * i - 0.03, 0.03 + 0.02 * i, 0.01 * i, 0.08, 0.008, 0.08));
        w.run(2);
        under.wake();
        under.friction = 0.25; // as the hand's item is: what lies on it slides off
        under.goal = new Vector3d(0.25, 0.25, 0.2);
        under.goalRot.set(under.rot);
        double fastest = 0;
        for (int i = 0; i < 120; i++) {
            w.step(1 / 60.0);
            for (Body b : over) fastest = Math.max(fastest, b.vel.length());
        }
        must(under.pos.distance(under.goal) < 0.02, "a driven body ends " + under.pos.distance(under.goal) + " off its goal");
        must(fastest < 1.6, "a pile is thrown at " + fastest + " by what is pulled out from under it");
        w.run(2);
        for (Body b : over) {
            // at rest in the box; one may have stayed on it, carried along
            must(b.vel.length() < 0.1 && b.low() > -0.004 && Math.abs(b.pos.x) < 0.44 && Math.abs(b.pos.z) < 0.44, "what lay on it ends at " + b.pos + ", going " + b.vel);
        }

        // taken out from under a pile as the hand takes it, the pile only comes down where it was
        w = chest();
        under = drop(w, 0, 0.009, 0, 0.1, 0.008, 0.1);
        over.clear();
        for (int i = 0; i < 4; i++) over.add(drop(w, 0.02 * i - 0.03, 0.03 + 0.02 * i, 0.01 * i, 0.08, 0.008, 0.08));
        w.run(2);
        List<Vector3d> lay = new ArrayList<>();
        for (Body b : over) lay.add(new Vector3d(b.pos));
        under.wake();
        under.passing = true;
        under.goal = new Vector3d(0, 0.25, 0);
        under.goalRot.set(under.rot);
        fastest = 0;
        for (int i = 0; i < 120; i++) {
            w.step(1 / 60.0);
            for (Body b : over) fastest = Math.max(fastest, b.vel.length());
        }
        must(under.pos.distance(under.goal) < 0.01 && !under.passing, "taken out from under a pile, a body ends " + under.pos.distance(under.goal) + " off its goal, passing " + under.passing);
        for (int i = 0; i < 4; i++) {
            Body b = over.get(i);
            must(b.asleep && Math.hypot(b.pos.x - lay.get(i).x, b.pos.z - lay.get(i).z) < 0.01 && Math.abs(lay.get(i).y - b.pos.y - 0.015) < 0.004 && fastest < 0.8,
                    "a pile whose lowest was taken out: one ends at " + b.pos + " from " + lay.get(i) + ", the fastest went " + fastest);
        }

        // thrown down hard, a thin plate does not go through the floor
        w = chest();
        Body thrown = drop(w, 0, 0.3, 0, 0.08, 0.006, 0.08);
        thrown.vel.set(1, -6, 0.5);
        thrown.spin.set(3, 1, 8);
        w.run(3);
        must(thrown.low() > -0.004 && thrown.asleep, "a thrown plate ends at " + thrown.low() + ", asleep " + thrown.asleep);
    }

    public static void main(String[] args) {
        long start = System.nanoTime();
        selfCheck();
        System.out.println("rigid bodies: self-check passed in " + (System.nanoTime() - start) / 1000000 + " ms");
    }
}
