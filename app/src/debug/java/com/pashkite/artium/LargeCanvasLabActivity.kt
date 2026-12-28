package com.pashkite.artium

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.Build
import android.view.WindowInsets
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.pashkite.artium.core.drawing.layer.ExperimentalLargeCanvas
import com.pashkite.artium.core.drawing.layer.LargeCanvasSession
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Isolated debug-only integration lab. It is intentionally not the normal Studio.
 * Only a private, fixed-size .atj document is used; saves are journal commits.
 * Actual sparse rendering and IO run on one worker, not the input/UI thread.
 */
@OptIn(ExperimentalLargeCanvas::class)
class LargeCanvasLabActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var session: LargeCanvasSession? = null // worker-owned
    private var disposed = false // main-thread only
    private var busy = false
    private var refreshPending = false
    private var originX = 0
    private var originY = 0
    private var active: Long? = null
    private var layers = emptyList<LargeCanvasSession.Layer>()
    private var mode = Mode.DRAW
    private enum class Mode { DRAW, ERASE, PAN }

    private lateinit var surface: LabSurface
    private lateinit var status: TextView
    private lateinit var xField: EditText
    private lateinit var yField: EditText
    private lateinit var layerText: TextView
    private lateinit var undoButton: Button
    private lateinit var redoButton: Button
    private val actions = ArrayList<Button>()
    private var canUndo = false
    private var canRedo = false
    private var note = "준비 중"
    private var storageBytes = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8),dp(8),dp(8),dp(8))
            setBackgroundColor(0xfff4f4f5.toInt())
        }
        val title = TextView(this).apply { text = "40,000 × 40,000 · 대형 캔버스 실험실"; textSize=18f; setTextColor(0xff202124.toInt()) }
        root.addView(title)
        status = TextView(this).apply {
            text = note; textSize = 13f
            setTextColor(0xff30343b.toInt()); contentDescription="large_canvas_lab_status"
        }
        root.addView(status)
        layerText = TextView(this).apply { text = "레이어 준비 중"; textSize=13f; setTextColor(0xff30343b.toInt()) }
        root.addView(layerText)
        val scroll = HorizontalScrollView(this)
        val toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, description: String, action: () -> Unit): Button =
            Button(this).apply {
                text=label; contentDescription=description; setOnClickListener { if (!busy && !disposed) action() }
                actions += this; toolbar.addView(this)
            }
        button("그리기", "lab_draw") { mode=Mode.DRAW; updateStatus("그리기") }
        button("지우기", "lab_erase") { mode=Mode.ERASE; updateStatus("지우기") }
        button("이동", "lab_pan") { mode=Mode.PAN; updateStatus("이동") }
        undoButton=button("취소", "lab_undo") { submit("실행 취소") { it.undo() } }
        redoButton=button("다시", "lab_redo") { submit("다시 실행") { it.redo() } }
        button("레이어 추가","lab_add_layer") {
            submit("레이어 추가") { s -> val id=s.addLayer("레이어 ${s.layers().size+1}"); return@submit id }
        }
        button("다음 레이어","lab_next_layer") {
            if (layers.isNotEmpty()) {
                active=layers[(layers.indexOfFirst { it.id == active } + 1).coerceAtLeast(0) % layers.size].id
                updateStatus("레이어 선택")
            }
        }
        button("표시/숨김","lab_visibility") {
            val selected=active ?: return@button
            submit("가시성 변경") { s ->
                val layer=s.layers().first { it.id==selected }
                s.updateLayer(layer.copy(visible=!layer.visible)); null
            }
        }
        button("투명도","lab_opacity") {
            val selected=active ?: return@button
            submit("투명도 변경") { s ->
                val layer=s.layers().first { it.id==selected }
                s.updateLayer(layer.copy(opacity=if(layer.opacity==1f) 0.5f else 1f)); null
            }
        }
        scroll.addView(toolbar); root.addView(scroll)
        val coords=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        fun coordinate(hint: String) = EditText(this).apply {
            inputType=InputType.TYPE_CLASS_NUMBER; this.hint=hint; setText("0"); setSingleLine()
            layoutParams=LinearLayout.LayoutParams(0,dp(48),1f)
        }
        xField=coordinate("X"); yField=coordinate("Y")
        coords.addView(xField); coords.addView(yField)
        val go=Button(this).apply {
            text="좌표 이동"; contentDescription="lab_go"
            setOnClickListener {
                if(!busy) navigate(xField.text.toString().toIntOrNull() ?: originX,yField.text.toString().toIntOrNull() ?: originY)
            }
        }
        actions+=go; coords.addView(go)
        root.addView(coords)
        surface=LabSurface(this).apply {
            contentDescription="large_canvas_lab_surface"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        root.addView(surface,LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,0,1f))
        val hint=TextView(this).apply {
            text="실험용 그림만 저장합니다. 펜을 떼면 실제 타일에 저장합니다. 미리보기는 단순 선이며 일반 Studio와 별개입니다."
            textSize=12f; setTextColor(0xff30343b.toInt())
        }
        root.addView(hint)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val system = if(Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars())
                else android.graphics.Insets.of(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            v.setPadding(dp(8)+system.left,dp(8)+system.top,dp(8)+system.right,dp(8)+system.bottom)
            insets
        }
        root.requestApplyInsets()
        updateControls()
    }

    private fun dp(value: Int)=(value*resources.displayMetrics.density+0.5f).toInt()

    private fun updateStatus(label: String) {
        note=label
        val current=layers.firstOrNull { it.id==active }
        status.text="$label · X $originX / Y $originY · 저장 $storageBytes bytes"
        layerText.text="레이어 ${layers.size}개 · ${current?.name ?: "선택 없음"} · ${mode.name} · ${if(current?.visible==false) "숨김" else "표시"}"
    }

    private fun updateControls() {
        actions.forEach { it.isEnabled=!busy && !disposed && sessionReady }
        undoButton.isEnabled=!busy && canUndo && sessionReady
        redoButton.isEnabled=!busy && canRedo && sessionReady
    }

    private var sessionReady=false
    private data class Region(val x:Int,val y:Int,val w:Int,val h:Int)
    private fun region(): Region? {
        if(surface.width<=0 || surface.height<=0) return null
        // 1:1 document pixels on typical screens; bound a viewport on high-DPI tablets.
        val factor=minOf(1f,2048f/maxOf(surface.width,surface.height))
        val w=(surface.width*factor).roundToInt().coerceAtLeast(1)
        val h=(surface.height*factor).roundToInt().coerceAtLeast(1)
        originX=originX.coerceIn(0,SIDE-w)
        originY=originY.coerceIn(0,SIDE-h)
        return Region(originX,originY,w,h)
    }
    private fun navigate(x:Int,y:Int) {
        originX=x; originY=y; submit("좌표 이동")
    }

    private fun refresh() {
        if(disposed) return
        if(busy) refreshPending=true else submit("준비")
    }

    /**
     * One job at a time, using a captured viewport. The UI is never asked to wait for
     * disk writes. While busy it rejects new strokes, and size changes coalesce.
     */
    private fun submit(label:String, operation: (LargeCanvasSession) -> Any? = { null }) {
        if (busy || disposed) return
        val r=region() ?: return
        busy=true; updateControls(); updateStatus("$label 중")
        worker.execute {
            var frame: Bitmap?=null
            try {
                val s=session ?: run {
                    val file=File(filesDir,"large-canvas-lab/lab-v1.atj")
                    (if(file.exists()) LargeCanvasSession.open(file) else LargeCanvasSession.create(file,SIDE,SIDE)).also { session=it }
                }
                val start=SystemClock.elapsedRealtimeNanos()
                val selected=operation(s)
                val editMs=(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
                val renderStart=SystemClock.elapsedRealtimeNanos()
                frame=s.viewport(r.x,r.y,r.w,r.h,Color.WHITE)
                val viewportMs=(SystemClock.elapsedRealtimeNanos()-renderStart)/1_000_000.0
                val result=checkNotNull(frame)
                val layerList=s.layers()
                val undo=s.canUndo; val redo=s.canRedo; val bytes=s.storageBytes
                runOnUiThread {
                    if(disposed) { result.recycle(); return@runOnUiThread }
                    layers=layerList
                    active=if(selected is Long && layers.any { it.id==selected }) selected
                        else active?.takeIf { id -> layers.any { it.id==id } } ?: layers.lastOrNull()?.id
                    canUndo=undo; canRedo=redo; storageBytes=bytes; sessionReady=true
                    surface.frame=result; surface.region=r; surface.invalidate()
                    xField.setText(r.x.toString()); yField.setText(r.y.toString())
                    busy=false; updateControls()
                    updateStatus("$label 완료 · 작업 ${editMs.roundToInt()}ms / 뷰 ${viewportMs.roundToInt()}ms")
                    if(refreshPending) { refreshPending=false; refresh() }
                }
                frame=null // ownership transferred to UI
            } catch (t: Exception) {
                frame?.recycle()
                runOnUiThread {
                    if(!disposed) {
                        busy=false
                        updateControls()
                        updateStatus("실패: ${t.message ?: t.javaClass.simpleName}")
                        // File is intentionally never deleted/reset on open or write failure.
                    }
                }
            }
        }
    }

    private fun commit(points: List<RawStylusPoint>, erase: Boolean) {
        val id=active ?: return
        if(points.isEmpty()) return
        val record=StrokeRecord(UUID.randomUUID().toString(),id.toString(),points,
            points.map { Vec2(it.x,it.y) },
            StrokeStyle("round",if(erase) BrushType.ERASER_PARTIAL else BrushType.ROUND_BRUSH,
                brushVersion=2,colorArgb=0xff202124,sizePx=if(erase) 28f else 8f,isEraser=erase),
            createdAtMs=System.currentTimeMillis())
        submit("획 저장") { s -> s.paint(id,record); null }
    }

    override fun onDestroy() {
        disposed=true
        // Close only after previously queued writes finish; avoid closing a live writer.
        worker.execute { session?.close(); session=null }
        worker.shutdown()
        super.onDestroy()
    }

    private inner class LabSurface(context:Context) : View(context) {
        var frame:Bitmap?=null
        var region:Region?=null
        private val bitmapPaint=Paint(Paint.FILTER_BITMAP_FLAG)
        private val previewPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE; strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND
        }
        private var pointer=-1
        private var gestureMode=Mode.DRAW
        private var points=ArrayList<RawStylusPoint>()
        private var line=Path()
        private var lastX=0f; private var lastY=0f
        private var downX=0f; private var downY=0f
        private var deltaX=0f; private var deltaY=0f
        private var overflow=false

        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            super.onSizeChanged(w,h,oldw,oldh)
            if(w>0 && h>0) post { refresh() }
        }

        override fun onDraw(canvas:Canvas) {
            canvas.drawColor(Color.WHITE)
            frame?.let { b ->
                val dx=if(pointer!=-1 && gestureMode==Mode.PAN) deltaX else 0f
                val dy=if(pointer!=-1 && gestureMode==Mode.PAN) deltaY else 0f
                canvas.drawBitmap(b,null,RectF(dx,dy,width+dx,height+dy),bitmapPaint)
            }
            if(pointer!=-1 && gestureMode!=Mode.PAN && points.isNotEmpty()) {
                previewPaint.color=if(gestureMode==Mode.ERASE) 0xffbbbbbb.toInt() else 0xff202124.toInt()
                val scale=width.toFloat()/(region?.w ?: width.coerceAtLeast(1))
                previewPaint.strokeWidth=(if(gestureMode==Mode.ERASE)28f else 8f)*scale
                canvas.drawPath(line,previewPaint)
                if(points.size==1) {
                    previewPaint.style=Paint.Style.FILL
                    canvas.drawCircle(lastX,lastY,previewPaint.strokeWidth/2,previewPaint)
                    previewPaint.style=Paint.Style.STROKE
                }
            }
        }

        private fun append(e:MotionEvent,index:Int,history:Int?=null) {
            if(points.size>=8192) { overflow=true; return }
            val r=region ?: return
            val sx=if(history==null)e.getX(index) else e.getHistoricalX(index,history)
            val sy=if(history==null)e.getY(index) else e.getHistoricalY(index,history)
            val x=(r.x+sx*r.w/width).coerceIn(0f,(SIDE-1).toFloat())
            val y=(r.y+sy*r.h/height).coerceIn(0f,(SIDE-1).toFloat())
            val tool=when(e.getToolType(index)) {
                MotionEvent.TOOL_TYPE_STYLUS -> StylusToolType.STYLUS
                MotionEvent.TOOL_TYPE_ERASER -> StylusToolType.ERASER
                MotionEvent.TOOL_TYPE_FINGER -> StylusToolType.FINGER
                MotionEvent.TOOL_TYPE_MOUSE -> StylusToolType.MOUSE
                else -> StylusToolType.UNKNOWN
            }
            fun axis(axis:Int)=if(history==null)e.getAxisValue(axis,index) else e.getHistoricalAxisValue(axis,index,history)
            val pressure=(if(history==null)e.getPressure(index) else e.getHistoricalPressure(index,history)).coerceIn(0f,1f)
            val ts=if(history==null)e.eventTime else e.getHistoricalEventTime(history)
            points.add(RawStylusPoint(x,y,ts,pressure,axis(MotionEvent.AXIS_TILT),axis(MotionEvent.AXIS_ORIENTATION),tool,
                pressureSupported=e.device?.getMotionRange(MotionEvent.AXIS_PRESSURE,e.source)!=null,
                tiltSupported=e.device?.getMotionRange(MotionEvent.AXIS_TILT,e.source)!=null,
                orientationSupported=e.device?.getMotionRange(MotionEvent.AXIS_ORIENTATION,e.source)!=null))
            if(points.size==1) line.moveTo(sx,sy) else line.lineTo(sx,sy)
            lastX=sx; lastY=sy
        }

        private fun finish(e:MotionEvent,index:Int) {
            if(gestureMode==Mode.PAN) {
                deltaX=e.getX(index)-downX; deltaY=e.getY(index)-downY
                val r=region
                if(r!=null) navigate(r.x-(deltaX*r.w/width).roundToInt(),r.y-(deltaY*r.h/height).roundToInt())
            } else {
                append(e,index)
                if(!overflow) commit(points.toList(),gestureMode==Mode.ERASE)
                else updateStatus("획 길이 실험 한도 초과: 저장하지 않음")
            }
            resetGesture()
        }

        private fun resetGesture() {
            pointer=-1; points.clear(); line.reset(); deltaX=0f; deltaY=0f
            invalidate()
        }

        override fun onTouchEvent(e:MotionEvent):Boolean {
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if(busy || !sessionReady || frame==null) return false
                    if(mode!=Mode.PAN && layers.none { it.id==active && it.visible }) {
                        updateStatus("표시 중인 레이어를 선택하세요")
                        return false
                    }
                    pointer=e.getPointerId(0); gestureMode=mode; overflow=false
                    if(e.getToolType(0)==MotionEvent.TOOL_TYPE_ERASER && mode!=Mode.PAN) gestureMode=Mode.ERASE
                    downX=e.x; downY=e.y; points=ArrayList(); line=Path()
                    if(gestureMode!=Mode.PAN) append(e,0)
                    parent.requestDisallowInterceptTouchEvent(true); invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    val i=e.findPointerIndex(pointer)
                    if(i<0) return true
                    if(gestureMode==Mode.PAN) { deltaX=e.getX(i)-downX; deltaY=e.getY(i)-downY }
                    else { for(h in 0 until e.historySize) append(e,i,h); append(e,i) }
                    invalidate()
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                    if(pointer==e.getPointerId(e.actionIndex)) {
                        finish(e,e.actionIndex)
                        parent.requestDisallowInterceptTouchEvent(false)
                    }
                }
                MotionEvent.ACTION_CANCEL -> { resetGesture(); parent.requestDisallowInterceptTouchEvent(false) }
            }
            return true
        }
    }
    companion object { private const val SIDE=40_000 }
}
