package pt.graveto.calc;
import java.math.BigDecimal;
import java.math.RoundingMode;
public final class AmountEditing {
    public static final class Change {
        public final String text; public final int cursor;
        public Change(String text,int cursor) {this.text=text;this.cursor=cursor;}
    }
    public static String raw(double value) {
        if(!Double.isFinite(value)) return "0";
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('-', '−');
    }
    public static String editDisplay(double value) {
        if(!Double.isFinite(value)) return "0";
        return BigDecimal.valueOf(value).setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('-', '−');
    }
    public static String display(double value) {
        if(!Double.isFinite(value)) return "indisponível";
        return BigDecimal.valueOf(value).setScale(2,RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }
    public static Change key(String text,int start,int end,String key) {
        int a=Math.max(0,Math.min(Math.min(start,end),text.length()));
        int b=Math.max(a,Math.min(Math.max(start,end),text.length()));
        if(key.equals("C")) return new Change("",0);
        if(key.equals("⌫")) {
            if(a==b && a>0) a--;
            return new Change(text.substring(0,a)+text.substring(b),a);
        }
        String insertion=key;
        if(key.equals(".")) {
            String rest=text.substring(0,a)+text.substring(b);
            int l=a,r=a;
            while(l>0 && (Character.isDigit(rest.charAt(l-1))||rest.charAt(l-1)=='.'))l--;
            while(r<rest.length() && (Character.isDigit(rest.charAt(r))||rest.charAt(r)=='.'))r++;
            if(rest.substring(l,r).contains(".")) return new Change(text,a);
            if(l==a) insertion="0.";
        }
        if("+−×÷".contains(key) && key.length()==1 && a==b && a>0 && "+−×÷".indexOf(text.charAt(a-1))>=0) a--;
        String result=text.substring(0,a)+insertion+text.substring(b);
        if(result.length()>80) return new Change(text,b);
        return new Change(result,a+insertion.length());
    }
}
