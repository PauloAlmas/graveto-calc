package pt.graveto.calc;
public final class GestureThreshold {
    private GestureThreshold() {}
    public static boolean completes(float distance, float width, boolean cancelled) {
        return !cancelled && width > 0 && Float.isFinite(width) && Float.isFinite(distance)
            && Math.abs(distance) >= width * 0.5f;
    }
}
