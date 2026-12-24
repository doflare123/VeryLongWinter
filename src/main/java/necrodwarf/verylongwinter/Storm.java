package necrodwarf.verylongwinter;

// Tick-based so pausing freezes the weather, independently of frame rate.
public record Storm(float gust, float driftX, float driftZ, float visibility) {
    public static Storm at(long tick) {
        double seconds = tick / 20.0;
        double front = 0.5 + 0.5 * Math.sin(seconds * 0.139 + 1.4 * Math.sin(seconds * 0.054));
        float gust = (float) (0.12 + 0.74 * front * front + 0.07 * (1 + Math.sin(seconds * 1.17)));
        double direction = 0.65 + 0.48 * Math.sin(seconds * 0.19);
        double speed = 0.08 + 0.38 * gust;
        return new Storm(gust, (float) (Math.cos(direction) * speed),
                (float) (Math.sin(direction) * speed), 7 + 58 * (1 - gust) * (1 - gust));
    }
}
