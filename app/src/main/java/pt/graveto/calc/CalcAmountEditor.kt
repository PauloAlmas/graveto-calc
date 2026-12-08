package pt.graveto.calc

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import kotlin.math.abs

// Keep editing independent from the Android keyboard connection.
class CalcAmountEditor @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : EditText(context, attrs) {
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF60B8FF.toInt(); strokeWidth = 2 * resources.displayMetrics.density }
    private var blinkOn = true
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var lastTapAt = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    var cursorDragging = false
        private set
    private var lastX = 0f
    private var lastY = 0f
    private var lens: android.widget.PopupWindow? = null
    private val hold = Runnable {
        cursorDragging = true
        parent?.requestDisallowInterceptTouchEvent(true)
        moveCaret(lastX,lastY)
    }
    private var lensAmount = ""
    private var lensCaretX = 0f
    private var lensView: android.view.View? = null
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.WHITE; textSize=38*resources.displayMetrics.scaledDensity
        typeface=android.graphics.Typeface.DEFAULT_BOLD
    }
    private fun moveCaret(x: Float, y: Float) {
        if(!isAttachedToWindow || windowToken == null) return
        val textLayout = layout ?: return
        requestFocus()
        val amount = text.toString()
        val line=0
        val minX=totalPaddingLeft+textLayout.getLineLeft(line)-scrollX
        val maxX=totalPaddingLeft+textLayout.getLineRight(line)-scrollX
        val boundedX=LensBounds.clamp(x,minX,maxX)
        val offset = getOffsetForPosition(boundedX,y).coerceIn(0,amount.length)
        setSelection(offset); blinkOn=true; invalidate()
        val density=resources.displayMetrics.density
        lensAmount=amount
        val zoom = lensPaint.textSize / textSize
        lensCaretX=textLayout.getPrimaryHorizontal(offset)*zoom
        val pad=22*density
        // Stable dimensions for the whole drag, including at either endpoint.
        val width=(lensPaint.measureText("888888")+pad*2).toInt()
        val height=(lensPaint.fontMetrics.bottom-lensPaint.fontMetrics.top+24*density).toInt()
        val loc=IntArray(2); getLocationOnScreen(loc)
        val screenWidth=resources.displayMetrics.widthPixels
        val left=(loc[0]+boundedX-width/2).toInt().coerceIn(0,(screenWidth-width).coerceAtLeast(0))
        val top=(loc[1]-height-8*density).toInt().coerceAtLeast(0)
        if(lens==null) {
            lensView = object : android.view.View(context) {
                override fun onDraw(canvas: Canvas) {
                    val bg=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xDD62556E.toInt() }
                    canvas.drawRoundRect(0f,0f,this.width.toFloat(),this.height.toFloat(),this.height/2f,this.height/2f,bg)
                    val baseline=(this.height-lensPaint.fontMetrics.bottom-lensPaint.fontMetrics.top)/2
                    val outline=android.graphics.Path()
                    outline.addRoundRect(0f,0f,this.width.toFloat(),this.height.toFloat(),this.height/2f,this.height/2f,android.graphics.Path.Direction.CW)
                    canvas.save(); canvas.clipPath(outline)
                    // Window with slack: centers on the cursor, but STOPS at the ends (no empty halves).
                    // Everything measured in pixels - no fixed character counting.
                    val fullWidth=lensPaint.measureText(lensAmount)
                    val padX=22*density
                    val start=if(fullWidth+2*padX<=this.width) (this.width-fullWidth)/2f
                        else (this.width/2f-lensCaretX).coerceIn(this.width-padX-fullWidth,padX)
                    canvas.drawText(lensAmount,start,baseline,lensPaint)
                    val cursorX=start+lensCaretX
                    canvas.drawLine(cursorX,10*density,cursorX,this.height-10*density,caretPaint)
                    canvas.restore()
                }
            }
            lens=android.widget.PopupWindow(lensView,width,height,false).apply {
                isTouchable=false; elevation=8*density; animationStyle=0
                showAtLocation(this@CalcAmountEditor,android.view.Gravity.TOP or android.view.Gravity.LEFT,left,top)
            }
        } else {
            lensView?.invalidate()
            lens?.update(left,top,-1,-1)
        }
    }
    private val blink = object : Runnable {
        override fun run() { blinkOn = !blinkOn; invalidate(); postDelayed(this, 500) }
    }
    init { showSoftInputOnFocus = false; isCursorVisible = false }
    fun hitsNumber(rawX: Float, rawY: Float): Boolean {
        val textLayout = layout ?: return false
        if(text.isEmpty()) return false
        val loc=IntArray(2); getLocationOnScreen(loc)
        val x=rawX-loc[0]-totalPaddingLeft+scrollX
        val y=rawY-loc[1]-totalPaddingTop+scrollY
        val line=textLayout.getLineForVertical(y.toInt())
        // 026 (Paulo's direct suggestion 15:27:30): slack of ONE "0" glyph on each
        // side - before it was a fixed 6dp and taps near the ends fell outside (no lens).
        val folga = paint.measureText("0")
        return y>=textLayout.getLineTop(line) && y<=textLayout.getLineBottom(line) &&
            x>=textLayout.getLineLeft(line)-folga && x<=textLayout.getLineRight(line)+folga
    }
    override fun onCheckIsTextEditor(): Boolean = true
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? = null
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(blink); postDelayed(blink,500) }
    override fun onDetachedFromWindow() { removeCallbacks(blink); removeCallbacks(hold); lens?.dismiss(); lens=null; super.onDetachedFromWindow() }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        lastX=event.x; lastY=event.y
        if(selectionStart != selectionEnd && selectionStart >= 0) return super.onTouchEvent(event)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if(!hitsNumber(event.rawX,event.rawY)) return false // outside the number: the touch belongs to the cell/sheet, never to the editor (lens only while editing)
                downX=event.x; downY=event.y; downAt=event.eventTime; cursorDragging=false
                removeCallbacks(hold); postDelayed(hold,ViewConfiguration.getLongPressTimeout().toLong())
                requestFocus(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(cursorDragging) moveCaret(event.x,event.y)
                else if(abs(event.x-downX)>ViewConfiguration.get(context).scaledTouchSlop || abs(event.y-downY)>ViewConfiguration.get(context).scaledTouchSlop) {
                    removeCallbacks(hold)
                    cursorDragging=true
                    lastTapAt=0
                    parent?.requestDisallowInterceptTouchEvent(true)
                    moveCaret(event.x,event.y)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if(event.actionMasked==MotionEvent.ACTION_UP) {
                    if(cursorDragging) moveCaret(event.x,event.y)
                    else {
                        val doubleTap = event.eventTime-lastTapAt <= ViewConfiguration.getDoubleTapTimeout() &&
                            abs(event.x-lastTapX)<ViewConfiguration.get(context).scaledDoubleTapSlop &&
                            abs(event.y-lastTapY)<ViewConfiguration.get(context).scaledDoubleTapSlop
                        if(doubleTap && text.isNotEmpty()) {
                            selectAll()
                            post { superPerformSelection() }
                            lastTapAt=0
                        } else {
                            setSelection(getOffsetForPosition(event.x,event.y).coerceIn(0,text.length))
                            lastTapAt=event.eventTime; lastTapX=event.x; lastTapY=event.y
                            blinkOn=true; invalidate(); performClick()
                        }
                    }
                }
                lens?.dismiss(); lens=null; cursorDragging=false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }
    private fun superPerformSelection() {
        if(isAttachedToWindow && text.isNotEmpty()) { requestFocus(); selectAll(); super.performLongClick() }
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val textLayout = layout ?: return
        if(!hasFocus() || !blinkOn || selectionStart<0 || selectionStart!=selectionEnd) return
        val offset=selectionStart.coerceIn(0,text.length)
        val line=textLayout.getLineForOffset(offset)
        val x=totalPaddingLeft+textLayout.getPrimaryHorizontal(offset)-scrollX
        val top=totalPaddingTop+textLayout.getLineTop(line)-scrollY
        val bottom=totalPaddingTop+textLayout.getLineBottom(line)-scrollY
        canvas.drawLine(x,top.toFloat(),x,bottom.toFloat(),caretPaint)
    }
}
