package pt.graveto.calc;
public final class LensBounds {
    public static float clamp(float position,float first,float last) {
        return Math.max(Math.min(first,last),Math.min(position,Math.max(first,last)));
    }
}
