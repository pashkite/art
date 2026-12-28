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
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.pashkite.artium.core.drawing.layer.MixedLabSession
import com.pashkite.artium.core.model.*
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Debug-only bound raster/vector experiment; normal Studio documents are never opened. */
class MixedCanvasLabActivity : Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private var session:MixedLabSession?=null // worker-owned
    private var disposed=false
    private var busy=false
    private var ready=false
    private var mode=MixedLabSession.Mode.RASTER
    private var originX=0
    private var originY=0
    private lateinit var status:TextView
    private lateinit var modeLabel:TextView
    private lateinit var surface:Surface
    private val buttons=ArrayList<Button>()

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            val b=if(android.os.Build.VERSION.SDK_INT>=30) insets.getInsets(android.view.WindowInsets.Type.systemBars())
                else android.graphics.Insets.of(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            v.setPadding(b.left,b.top,b.right,b.bottom); insets
        }
        root.addView(TextView(this).apply { text="40,000 × 40,000 · 혼합 채색·선화 Lab"; textSize=20f; setTextColor(Color.BLACK) })
        status=TextView(this).apply { text="준비 중"; contentDescription="mixed_lab_status"; setTextColor(Color.BLACK) }
        root.addView(status)
        modeLabel=TextView(this).apply { text="채색 모드"; contentDescription="mixed_lab_mode"; setTextColor(Color.BLACK) }
        root.addView(modeLabel)
        val toolbar=LinearLayout(this)
        fun button(label:String,desc:String,action:()->Unit) {
            val b=Button(this).apply {
                text=label; contentDescription=desc; setOnClickListener { if(ready && !busy && !disposed && !surface.drawing) action() }
                isEnabled=false
            }
            buttons+=b; toolbar.addView(b)
        }
        button("채색","mixed_lab_raster") { mode=MixedLabSession.Mode.RASTER; modeLabel.text="채색 모드" }
        button("선화","mixed_lab_vector") { mode=MixedLabSession.Mode.VECTOR; modeLabel.text="선화 모드" }
        button("오른쪽","mixed_lab_pan") { navigate(originX+SIDE,originY) }
        button("처음","mixed_lab_origin") { navigate(0,0) }
        button("끝","mixed_lab_far") { navigate(DOC-SIDE,DOC-SIDE) }
        root.addView(HorizontalScrollView(this).apply { addView(toolbar) })
        surface=Surface(this).apply {
            contentDescription="mixed_lab_surface"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        root.addView(surface,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(TextView(this).apply { text="실험용 채색·선화 저장 · 일반 Studio와 별개 · 통합 실행 취소 미지원 · 저장 중 입력 대기"; setTextColor(Color.BLACK) })
        setContentView(root); root.requestApplyInsets()
        submit("준비")
    }

    private fun navigate(nx:Int,ny:Int) {
        originX=nx.coerceIn(0,DOC-SIDE); originY=ny.coerceIn(0,DOC-SIDE)
        ready=false
        surface.frame=null
        surface.invalidate()
        submit("이동")
    }

    private fun submit(label:String, edit:(MixedLabSession)->Any?={null}) {
        if(busy || disposed) return
        val ox=originX; val oy=originY
        busy=true; buttons.forEach { it.isEnabled=false }
        status.text="$label 중"
        worker.execute {
            var bitmap:Bitmap?=null
            try {
                val s=session ?: MixedLabSession.open(File(filesDir,"bound-canvas.mixlab")).also { session=it }
                val editStart=SystemClock.elapsedRealtimeNanos()
                val detail=edit(s)
                val editMs=(SystemClock.elapsedRealtimeNanos()-editStart)/1_000_000.0
                val renderStart=SystemClock.elapsedRealtimeNanos()
                bitmap=s.render(ox,oy)
                val renderMs=(SystemClock.elapsedRealtimeNanos()-renderStart)/1_000_000.0
                val pixels=IntArray(SIDE*SIDE)
                bitmap.getPixels(pixels,0,SIDE,0,0,SIDE,SIDE)
                val nonempty=pixels.count { (it ushr 24)!=0 }
                // Public Bitmap pixels are unpremultiplied. Actual finger
                // pressure/anti-aliasing can produce no fully opaque pixels.
                // Distinct color families at nontrivial alpha provide a real
                // channel test without requiring one exact opaque ARGB value.
                val blue=pixels.count { p ->
                    val a=p ushr 24;val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val b=p and 255
                    a>=32 && b>r+60 && b>g+35
                }
                val ink=pixels.count { p ->
                    val a=p ushr 24;val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val b=p and 255
                    a>=32 && maxOf(r,g,b)<=70 && maxOf(r,g,b)-minOf(r,g,b)<=20
                }
                val digest=java.security.MessageDigest.getInstance("SHA-256")
                val bytes=java.nio.ByteBuffer.allocate(pixels.size*4)
                bytes.asIntBuffer().put(pixels)
                val hash=digest.digest(bytes.array()).joinToString("") { "%02x".format(it.toInt() and 255) }
                val result=checkNotNull(bitmap)
                runOnUiThread {
                    if(disposed) { result.recycle(); return@runOnUiThread }
                    // Displayed bitmaps are GC-owned: never recycle a bitmap retained by RenderThread.
                    surface.frame=result; surface.finishPreview(); surface.invalidate()
                    ready=true; busy=false; buttons.forEach { it.isEnabled=true }
                    status.text="$label 완료 · X $ox / Y $oy · pixels $nonempty · SHA $hash · blue $blue · ink $ink" + if(detail is Int) " · points $detail · edit ${editMs.toInt()}ms · view ${renderMs.toInt()}ms" else " · view ${renderMs.toInt()}ms"
                }
                bitmap=null
            } catch(e:Exception) {
                bitmap?.recycle()
                runOnUiThread {
                    if(!disposed) {
                        busy=false; ready=false
                        surface.finishPreview()
                        status.text="실패: ${e.message ?: e.javaClass.simpleName} (파일 보존, 재실행 필요)"
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        disposed=true
        surface.frame=null
        worker.execute { session?.close(); session=null }
        worker.shutdown()
        super.onDestroy()
    }

    private inner class Surface(context:Context):View(context) {
        var frame:Bitmap?=null
        private val bitmapPaint=Paint(Paint.FILTER_BITMAP_FLAG)
        private val preview=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=0xff202124.toInt(); style=Paint.Style.STROKE
            strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND
        }
        private val path=Path()
        private var pointer=-1
        private var pending=false
        val drawing:Boolean get()=pointer!=-1
        private var overflow=false
        private val points=ArrayList<RawStylusPoint>()
        private fun box():RectF {
            val side=minOf(width,height).toFloat()
            return RectF((width-side)/2,(height-side)/2,(width+side)/2,(height+side)/2)
        }
        override fun onDraw(canvas:Canvas) {
            canvas.drawColor(0xffeeeeee.toInt())
            val b=box()
            canvas.save()
            canvas.clipRect(b)
            canvas.drawColor(Color.WHITE)
            frame?.let { canvas.drawBitmap(it,null,b,bitmapPaint) }
            preview.strokeWidth=8f*b.width()/SIDE
            preview.color=if(mode==MixedLabSession.Mode.RASTER) 0xff1976d2.toInt() else 0xff202124.toInt()
            if(pointer!=-1 || pending) canvas.drawPath(path,preview)
            canvas.restore()
        }
        private fun add(event:MotionEvent,i:Int,h:Int?=null) {
            if(points.size>=8192) { overflow=true; return }
            val b=box()
            if(b.width()<=0f) return
            val sx=if(h==null) event.getX(i) else event.getHistoricalX(i,h)
            val sy=if(h==null) event.getY(i) else event.getHistoricalY(i,h)
            // View.x/y are positions in its parent, NOT the document origin.
            // Use distinctly named outer coordinates for mapping input and preview.
            val px=(originX+(sx-b.left)*SIDE/b.width()).coerceIn(originX.toFloat(),(originX+SIDE-1).toFloat())
            val py=(originY+(sy-b.top)*SIDE/b.height()).coerceIn(originY.toFloat(),(originY+SIDE-1).toFloat())
            fun axis(a:Int)=if(h==null)event.getAxisValue(a,i) else event.getHistoricalAxisValue(a,i,h)
            val tool=when(event.getToolType(i)) {
                MotionEvent.TOOL_TYPE_STYLUS -> StylusToolType.STYLUS
                MotionEvent.TOOL_TYPE_FINGER -> StylusToolType.FINGER
                MotionEvent.TOOL_TYPE_MOUSE -> StylusToolType.MOUSE
                else -> StylusToolType.UNKNOWN
            }
            val pressure=(if(h==null)event.getPressure(i) else event.getHistoricalPressure(i,h)).coerceIn(0f,1f)
            points.add(RawStylusPoint(px,py,if(h==null)event.eventTime else event.getHistoricalEventTime(h),
                pressure,axis(MotionEvent.AXIS_TILT),axis(MotionEvent.AXIS_ORIENTATION),tool,
                event.device?.getMotionRange(MotionEvent.AXIS_PRESSURE,event.source)!=null,
                event.device?.getMotionRange(MotionEvent.AXIS_TILT,event.source)!=null,
                event.device?.getMotionRange(MotionEvent.AXIS_ORIENTATION,event.source)!=null))
            val vx=b.left+(px-originX)*b.width()/SIDE
            val vy=b.top+(py-originY)*b.height()/SIDE
            if(points.size==1) path.moveTo(vx,vy) else path.lineTo(vx,vy)
        }
        fun finishPreview() { pending=false; path.reset(); invalidate() }
        private fun reset() { points.clear(); pointer=-1; finishPreview() }
        override fun onTouchEvent(e:MotionEvent):Boolean {
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if(!ready || busy || disposed || !box().contains(e.x,e.y) ||
                        e.getToolType(0)==MotionEvent.TOOL_TYPE_ERASER) return false
                    reset(); pointer=e.getPointerId(0); overflow=false; add(e,0)
                }
                MotionEvent.ACTION_MOVE -> {
                    val i=e.findPointerIndex(pointer)
                    if(i>=0) { for(h in 0 until e.historySize) add(e,i,h); add(e,i) }
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> if(pointer==e.getPointerId(e.actionIndex)) {
                    add(e,e.actionIndex)
                    if(!overflow && points.isNotEmpty()) {
                        val captured=points.toList()
                        val record=StrokeRecord(UUID.randomUUID().toString(),"mixed-lab",captured,
                            captured.map { Vec2(it.x,it.y) },
                            StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=if(mode==MixedLabSession.Mode.RASTER) 0xff1976d2L else 0xff202124L,sizePx=8f),
                            isVector=mode==MixedLabSession.Mode.VECTOR,createdAtMs=System.currentTimeMillis())
                        val selected=mode
                        pending=true; pointer=-1; points.clear()
                        submit("획 저장") { it.append(selected,record); captured.size }
                    } else { status.text="획 길이 한도 초과: 저장하지 않음"; reset() }
                }
                MotionEvent.ACTION_CANCEL -> if(drawing) reset()
            }
            invalidate()
            return true
        }
    }
    companion object {
        private const val DOC=MixedLabSession.DOCUMENT_SIDE
        private const val SIDE=MixedLabSession.VIEW_SIDE
    }
}
