package net.oddship.movealarm;

import java.util.ArrayDeque;

final class MovementCounter {
    enum Joint {
        LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_ELBOW, RIGHT_ELBOW, LEFT_WRIST, RIGHT_WRIST,
        LEFT_HIP, RIGHT_HIP, LEFT_ANKLE, RIGHT_ANKLE
    }

    record Point(float x, float y, float z, float confidence) {
        Point(float x, float y, float confidence) { this(x, y, 0, confidence); }
        boolean visible() { return confidence >= .60f; }
        double distance(Point other) { return Math.hypot(x - other.x, y - other.y); }
        Point minus(Point other) { return new Point(x - other.x, y - other.y, z - other.z, 1); }
    }

    record Frame(Point[] joints) {
        Point get(Joint joint) { return joints[joint.ordinal()]; }
        boolean sees(Joint... required) {
            for (Joint joint : required) if (!get(joint).visible()) return false;
            return true;
        }
    }

    record Result(int count, String cue) {}
    private enum Phase { READY, EXTENDED, BETWEEN }
    private record Reading(Phase phase, String cue) {}
    private record Motion(long time, double torso, Point center, Point leftWrist, Point rightWrist) {}

    private static final Joint[][] SIDES = {
        {Joint.LEFT_SHOULDER, Joint.LEFT_ELBOW, Joint.LEFT_WRIST, Joint.LEFT_HIP, Joint.LEFT_ANKLE},
        {Joint.RIGHT_SHOULDER, Joint.RIGHT_ELBOW, Joint.RIGHT_WRIST, Joint.RIGHT_HIP, Joint.RIGHT_ANKLE}
    };

    private static final long LOST_AFTER_MS = 420;
    private static final long STABLE_MS = 65;
    private static final long MIN_REP_MS = 350;
    private final Exercise exercise;
    private final ArrayDeque<Motion> history = new ArrayDeque<>();
    private Phase candidate = Phase.BETWEEN;
    private boolean ready;
    private boolean extended;
    private long candidateSince;
    private long startedAt;
    private long lastVisible = -1;
    private int reps;
    private long movingMs;

    MovementCounter(Exercise exercise, int progress) {
        this.exercise = exercise;
        reps = progress;
        movingMs = progress;
    }

    int savedProgress() { return exercise == Exercise.DANCE ? (int) movingMs : reps; }
    private int count() { return exercise == Exercise.DANCE ? (int) (movingMs / 1000) : reps; }

    void pauseTracking() {
        ready = false;
        extended = false;
        candidate = Phase.BETWEEN;
        lastVisible = -1;
        history.clear();
    }

    Result accept(Frame frame, long now) {
        if (lastVisible >= 0 && now - lastVisible > LOST_AFTER_MS) pauseTracking();
        if (exercise == Exercise.DANCE) return dance(frame, now);
        Reading reading = exercise == Exercise.PUSH_UP ? pushUp(frame) : jack(frame);
        if (reading == null) {
            candidate = Phase.BETWEEN;
            return new Result(count(), exercise == Exercise.PUSH_UP
                    ? "Keep your shoulders and hands in view" : "Keep your hands and feet in view");
        }

        lastVisible = now;
        if (reading.phase() != candidate) {
            candidate = reading.phase();
            candidateSince = now;
        }
        if (now - candidateSince >= STABLE_MS) {
            if (candidate == Phase.READY) {
                if (extended) {
                    if (now - startedAt >= MIN_REP_MS) reps++;
                    extended = false;
                }
                ready = true;
            } else if (candidate == Phase.EXTENDED && ready && !extended) {
                extended = true;
                ready = false;
            }
        }
        String cue = reading.cue();
        if (ready) {
            cue = exercise == Exercise.PUSH_UP ? "Bend your elbows to lower down" : "Feet apart, hands overhead";
            if (candidate == Phase.READY) startedAt = now;
        } else if (extended) {
            cue = exercise == Exercise.PUSH_UP ? "Press back up" : "Feet together, arms down";
        }
        return new Result(count(), cue);
    }

    private Reading pushUp(Frame frame) {
        Joint[] best = null;
        float confidence = 0;
        for (Joint[] side : SIDES) {
            if (!frame.sees(side)) continue;
            float sideConfidence = 0;
            for (Joint joint : side) sideConfidence += frame.get(joint).confidence();
            if (sideConfidence > confidence) { best = side; confidence = sideConfidence; }
        }
        if (best == null) return frontPushUp(frame);
        Point shoulder = frame.get(best[0]);
        Point elbow = frame.get(best[1]);
        Point wrist = frame.get(best[2]);
        Point hip = frame.get(best[3]);
        Point ankle = frame.get(best[4]);
        if (Math.abs(shoulder.x() - hip.x()) < 1.15 * Math.abs(shoulder.y() - hip.y())
                || angle(shoulder, hip, ankle) < 140
                || wrist.y() <= shoulder.y()) {
            return frontPushUp(frame);
        }
        double elbowAngle = angle(shoulder, elbow, wrist);
        Phase phase = Phase.BETWEEN;
        if (elbowAngle >= 155) phase = Phase.READY;
        else if (elbowAngle <= 105) phase = Phase.EXTENDED;
        return new Reading(phase, "Start in a high plank");
    }

    private Reading frontPushUp(Frame frame) {
        if (!frame.sees(Joint.LEFT_SHOULDER, Joint.RIGHT_SHOULDER, Joint.LEFT_ELBOW, Joint.RIGHT_ELBOW,
                Joint.LEFT_WRIST, Joint.RIGHT_WRIST)) return null;

        Point leftShoulder = frame.get(Joint.LEFT_SHOULDER);
        Point rightShoulder = frame.get(Joint.RIGHT_SHOULDER);
        Point leftWrist = frame.get(Joint.LEFT_WRIST);
        Point rightWrist = frame.get(Joint.RIGHT_WRIST);
        Point shoulders = midpoint(leftShoulder, rightShoulder);
        Point wrists = midpoint(leftWrist, rightWrist);
        Point leftHip = frame.get(Joint.LEFT_HIP);
        Point rightHip = frame.get(Joint.RIGHT_HIP);
        double width = Math.abs(leftShoulder.x() - rightShoulder.x());
        double height = wrists.y() - shoulders.y();
        boolean hipsVisible = leftHip.visible() || rightHip.visible();
        Point hips = leftHip.visible() && rightHip.visible() ? midpoint(leftHip, rightHip)
                : leftHip.visible() ? leftHip : rightHip;
        // At a low, head-on angle the hips should sit near or farther back than the shoulders.
        boolean frontal = width >= 12 && Math.abs(leftShoulder.y() - rightShoulder.y()) < .48 * width
                && Math.abs(leftShoulder.z() - rightShoulder.z()) < .8 * width;
        boolean plank = hipsVisible ? hips.z() - shoulders.z() > .40 * width
                || Math.abs(hips.y() - shoulders.y()) < .36 * width
                : rearFeetVisible(frame, shoulders, width);
        Reading base = new Reading(Phase.BETWEEN, "Get into a high plank");
        if (!frontal || (!plank && !(ready || extended)) || height <= 0) return base;
        if (hipsVisible && !plank && hips.y() - shoulders.y() > .7 * width) return base;
        double leftAngle = angle(leftShoulder, frame.get(Joint.LEFT_ELBOW), leftWrist);
        double rightAngle = angle(rightShoulder, frame.get(Joint.RIGHT_ELBOW), rightWrist);
        Phase phase = Phase.BETWEEN;
        if (plank && Math.min(leftAngle, rightAngle) >= 147 && height > .47 * width) phase = Phase.READY;
        else if (Math.max(leftAngle, rightAngle) <= 122 && height < .70 * width) phase = Phase.EXTENDED;
        return new Reading(phase, base.cue());
    }

    private boolean rearFeetVisible(Frame frame, Point shoulders, double width) {
        if (!frame.sees(Joint.LEFT_ANKLE, Joint.RIGHT_ANKLE)) return false;
        Point ankles = midpoint(frame.get(Joint.LEFT_ANKLE), frame.get(Joint.RIGHT_ANKLE));
        return ankles.z() - shoulders.z() > .75 * width
                && Math.abs(ankles.x() - shoulders.x()) < .8 * width
                && ankles.y() - shoulders.y() < 1.7 * width;
    }

    private Reading jack(Frame frame) {
        if (!frame.sees(Joint.LEFT_SHOULDER, Joint.RIGHT_SHOULDER, Joint.LEFT_WRIST,
                Joint.RIGHT_WRIST, Joint.LEFT_HIP, Joint.RIGHT_HIP, Joint.LEFT_ANKLE, Joint.RIGHT_ANKLE)) return null;
        Point shoulders = midpoint(frame.get(Joint.LEFT_SHOULDER), frame.get(Joint.RIGHT_SHOULDER));
        Point hips = midpoint(frame.get(Joint.LEFT_HIP), frame.get(Joint.RIGHT_HIP));
        double torso = shoulders.distance(hips);
        if (torso < 1) return null;
        Point leftWrist = frame.get(Joint.LEFT_WRIST);
        Point rightWrist = frame.get(Joint.RIGHT_WRIST);
        double footSpread = Math.abs(frame.get(Joint.LEFT_ANKLE).x() - frame.get(Joint.RIGHT_ANKLE).x()) / torso;
        boolean armsUp = Math.max(leftWrist.y(), rightWrist.y()) < shoulders.y() - .25 * torso;
        boolean armsDown = Math.min(leftWrist.y(), rightWrist.y()) > shoulders.y() + .42 * torso;
        Phase phase = Phase.BETWEEN;
        if (footSpread < .60 && armsDown) phase = Phase.READY;
        else if (footSpread > 1.08 && armsUp) phase = Phase.EXTENDED;
        return new Reading(phase, "Start with feet together and arms down");
    }

    private Result dance(Frame frame, long now) {
        if (!frame.sees(Joint.LEFT_SHOULDER, Joint.RIGHT_SHOULDER, Joint.LEFT_HIP,
                Joint.RIGHT_HIP, Joint.LEFT_WRIST, Joint.RIGHT_WRIST)) {
            history.clear();
            lastVisible = -1;
            return new Result(count(), "Keep your shoulders, hips and hands in view");
        }
        Point shoulders = midpoint(frame.get(Joint.LEFT_SHOULDER), frame.get(Joint.RIGHT_SHOULDER));
        Point hips = midpoint(frame.get(Joint.LEFT_HIP), frame.get(Joint.RIGHT_HIP));
        double torso = shoulders.distance(hips);
        if (torso < 1) { pauseTracking(); return new Result(count(), "Step into the camera frame"); }
        Motion sample = new Motion(now, torso, midpoint(shoulders, hips),
                frame.get(Joint.LEFT_WRIST).minus(shoulders), frame.get(Joint.RIGHT_WRIST).minus(shoulders));
        long elapsed = lastVisible < 0 ? 0 : now - lastVisible;
        lastVisible = now;
        while (!history.isEmpty() && now - history.getFirst().time() > 310) history.removeFirst();
        Motion prior = history.peekFirst();
        history.addLast(sample);
        boolean moving = false;
        if (prior != null && now - prior.time() >= 125) {
            double scale = (torso + prior.torso()) / 2;
            double upper = (sample.leftWrist().distance(prior.leftWrist())
                    + sample.rightWrist().distance(prior.rightWrist())) / (2 * scale);
            double shift = sample.center().distance(prior.center()) / scale;
            moving = upper > .18 || shift > .15;
        }
        if (moving) movingMs += Math.min(elapsed, 110);
        return new Result(count(), moving ? "Keep moving" : "Move your arms or step side to side");
    }

    private static Point midpoint(Point a, Point b) {
        return new Point((a.x() + b.x()) / 2, (a.y() + b.y()) / 2, (a.z() + b.z()) / 2, 1);
    }

    private static double angle(Point a, Point b, Point c) {
        Point x = a.minus(b);
        Point y = c.minus(b);
        double length = Math.hypot(x.x(), x.y()) * Math.hypot(y.x(), y.y());
        if (length < 1) return 0;
        double cosine = (x.x() * y.x() + x.y() * y.y()) / length;
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosine))));
    }
}
