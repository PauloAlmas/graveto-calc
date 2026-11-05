package pt.graveto.calc;
public final class LensText {
    public static String around(String amount,int position) {
        int at=Math.max(0,Math.min(position,amount.length()));
        int from=Math.max(0,at-3), to=Math.min(amount.length(),at+3);
        return amount.substring(from,at)+"│"+amount.substring(at,to);
    }
}
