package pt.graveto.calc;
public final class LiveExpression {
    private final String s; private int i;
    private LiveExpression(String s) { this.s=s; }
    public static boolean isCalculation(String text) {
        for(int p=0;p<text.length();p++) {
            char c=text.charAt(p);
            if(c=='+'||c=='×'||c=='÷'||(c=='−'&&p>0))return true;
        }
        return false;
    }
    public static Double evaluate(String text) {
        String s=text.trim().replace(',', '.').replace('-', '−');
        // An unfinished operator keeps the last complete prefix (1+ -> 1).
        while(!s.isEmpty() && "+−×÷".indexOf(s.charAt(s.length()-1))>=0)s=s.substring(0,s.length()-1);
        if(s.isEmpty())return null;
        try {
            LiveExpression parser=new LiveExpression(s); double value=parser.expression();
            return parser.i==s.length()&&Double.isFinite(value)?value:null;
        } catch(IllegalArgumentException e) {return null;}
    }
    private double number() {
        double sign=1;
        if(i<s.length()&&(s.charAt(i)=='−'||s.charAt(i)=='+')) {if(s.charAt(i++)=='−')sign=-1;}
        int start=i; boolean dot=false,digit=false;
        while(i<s.length()) {
            char c=s.charAt(i);
            if(c>='0'&&c<='9') {digit=true;i++;}
            else if(c=='.'&&!dot) {dot=true;i++;}
            else break;
        }
        if(!digit)throw new IllegalArgumentException();
        return sign*Double.parseDouble(s.substring(start,i));
    }
    private double term() {
        double value=number();
        while(i<s.length()&&(s.charAt(i)=='×'||s.charAt(i)=='÷')) {
            char op=s.charAt(i++);double rhs=number();
            if(op=='÷'&&rhs==0)throw new IllegalArgumentException();
            value=op=='×'?value*rhs:value/rhs;
        }
        return value;
    }
    private double expression() {
        double value=term();
        while(i<s.length()&&(s.charAt(i)=='+'||s.charAt(i)=='−')) {
            char op=s.charAt(i++);double rhs=term();value=op=='+'?value+rhs:value-rhs;
        }
        return value;
    }
}
