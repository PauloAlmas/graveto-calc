package pt.graveto.calc
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt
class HistoryChart(context:Context,private val points:List<Pair<String,Double>>,private val currency:String):View(context) {
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG)
    private var selected=points.lastIndex
    private val d get()=resources.displayMetrics.density
    private val left get()=52*d
    private val right get()=width-8*d
    init { isClickable=true }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                selected=(((e.x-left)/(right-left).coerceAtLeast(1f)).coerceIn(0f,1f)*points.lastIndex).roundToInt()
                invalidate();return true
            }
            MotionEvent.ACTION_UP -> { parent?.requestDisallowInterceptTouchEvent(false); performClick();return true }
            MotionEvent.ACTION_CANCEL -> { parent?.requestDisallowInterceptTouchEvent(false);return true }
        }
        return true
    }
    override fun performClick():Boolean { super.performClick();return true }
    override fun onDraw(c:Canvas) {
        val top=8*d; val bottom=height-22*d
        val lo=points.minOf { it.second }; val hi=points.maxOf { it.second }; val range=(hi-lo).takeIf { it>0 }?:1.0
        fun x(i:Int)=left+(right-left)*i/points.lastIndex
        fun y(i:Int)=bottom-((points[i].second-lo)/range*(bottom-top)).toFloat()
        pen.textSize=10*resources.displayMetrics.scaledDensity;pen.strokeWidth=d
        for(i in 0..2) {
            val yy=top+(bottom-top)*i/2
            pen.color=0x33FFFFFF;c.drawLine(left,yy,right,yy,pen)
            pen.color=0xFFCCCCD5.toInt()
            val label="%.3f".format(hi-(hi-lo)*i/2)
            // Fit even large/exotic currency values into the fixed axis margin.
            pen.textSize=10*resources.displayMetrics.scaledDensity
            val maxWidth=left-6*d
            if(pen.measureText(label)>maxWidth) pen.textSize*=maxWidth/pen.measureText(label)
            c.drawText(label,left-4*d-pen.measureText(label),yy+4*d,pen)
        }
        pen.textSize=10*resources.displayMetrics.scaledDensity
        for(j in 0..2) {
            val i=points.lastIndex*j/2; val date=points[i].first.substring(5).replace('-','/')
            val xx=(x(i)-pen.measureText(date)/2).coerceIn(left,width-pen.measureText(date)-2*d)
            c.drawText(date,xx,height-5*d,pen)
        }
        val path=Path();points.indices.forEach { i -> if(i==0)path.moveTo(x(i),y(i)) else path.lineTo(x(i),y(i)) }
        pen.color=0xFF60B8FF.toInt();pen.strokeWidth=2*d;pen.style=Paint.Style.STROKE;c.drawPath(path,pen);pen.style=Paint.Style.FILL
        val xx=x(selected);val yy=y(selected)
        pen.color=0x99FFFFFF.toInt();pen.strokeWidth=d;c.drawLine(xx,top,xx,bottom,pen)
        pen.color=0xFF60B8FF.toInt();c.drawCircle(xx,yy,4*d,pen)
        val value="${"%.4f".format(points[selected].second)} $currency"
        val date=points[selected].first
        val valueSize=14*resources.displayMetrics.scaledDensity
        val dateSize=10*resources.displayMetrics.scaledDensity
        pen.typeface=Typeface.DEFAULT_BOLD;pen.textSize=valueSize
        val valueWidth=pen.measureText(value)
        pen.typeface=Typeface.DEFAULT;pen.textSize=dateSize
        val bw=(maxOf(valueWidth,pen.measureText(date))+16*d).coerceAtMost(width-4*d)
        val bh=40*d
        val bx=(xx-bw/2).coerceIn(2*d,width-bw-2*d)
        val by=if(yy-bh-9*d>=top) yy-bh-9*d else (yy+9*d).coerceAtMost(bottom-bh)
        pen.color=0xF02983DA.toInt();c.drawRoundRect(bx,by,bx+bw,by+bh,6*d,6*d,pen)
        pen.color=Color.WHITE;pen.typeface=Typeface.DEFAULT_BOLD;pen.textSize=valueSize
        if(pen.measureText(value)>bw-12*d) pen.textSize*=(bw-12*d)/pen.measureText(value)
        c.drawText(value,bx+(bw-pen.measureText(value))/2,by+17*d,pen)
        pen.typeface=Typeface.DEFAULT;pen.textSize=dateSize
        c.drawText(date,bx+(bw-pen.measureText(date))/2,by+33*d,pen)
        contentDescription="${points[selected].first}: ${points[selected].second} $currency"
    }
}
