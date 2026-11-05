package pt.graveto.calc
import android.content.Context
import android.view.MotionEvent
import android.widget.ScrollView
class PullRatesScroll(context: Context): ScrollView(context) {
    var onRefresh: (() -> Unit)? = null
    var onPull: ((Boolean) -> Unit)? = null
    var onScrolled: ((Int) -> Unit)? = null
    private var startY=0f
    private var startX=0f
    private var pulling=false
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if(e.actionMasked==MotionEvent.ACTION_DOWN) { startY=e.y; startX=e.x; pulling=false }
        if(e.actionMasked==MotionEvent.ACTION_MOVE && scrollY==0 && e.y-startY>12*resources.displayMetrics.density && e.y-startY>kotlin.math.abs(e.x-startX)*1.5f) { pulling=true; return true }
        return super.onInterceptTouchEvent(e)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startY=e.y; startX=e.x; pulling=false }
            MotionEvent.ACTION_MOVE -> {
                val distance=e.y-startY
                if(scrollY==0 && distance>12*resources.displayMetrics.density && distance>kotlin.math.abs(e.x-startX)*1.5f) pulling=true
                if(pulling) {
                    val offset=(distance*0.45f).coerceIn(0f,140*resources.displayMetrics.density)
                    getChildAt(0)?.translationY=offset
                    onPull?.invoke(offset>=64*resources.displayMetrics.density)
                    return true
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> if(pulling) {
                val enough=e.actionMasked==MotionEvent.ACTION_UP && (getChildAt(0)?.translationY?:0f)>=64*resources.displayMetrics.density
                getChildAt(0)?.animate()?.translationY(0f)?.setDuration(180)?.start(); pulling=false
                if(enough) onRefresh?.invoke() else onPull?.invoke(false)
                return true
            }
        }
        return super.onTouchEvent(e)
    }
    override fun onScrollChanged(l:Int,t:Int,oldl:Int,oldt:Int) { super.onScrollChanged(l,t,oldl,oldt); onScrolled?.invoke(t) }
}
