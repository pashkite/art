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
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean

/** Debug-only bound raster/vector experiment; normal Studio documents are never opened. */
class MixedCanvasLabActivity : Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private var session:MixedLabSession?=null // worker-owned
    private var disposed=false
    private var busy=false // initial load / navigation only
    private data class Pending(val sequence:Long,val preview:Path,val color:Int,val points:Int)
    private val pending=ArrayList<Pending>() // UI-thread confined
    private val submitted=AtomicLong()
    private val committed=AtomicLong()
    private val poisoned=AtomicBoolean()
    private var visibleSequence=0L
    private val pendingPointCount get()=pending.sumOf { it.points }
    private fun inputAllowed()=ready && !busy && !disposed && !poisoned.get() &&
        pending.size<MAX_PENDING && pendingPointCount<MAX_PENDING_POINTS
    private var ready=false
    private var optimizedLab=false
    private var mode=MixedLabSession.Mode.RASTER
    private var originX=0
    private var originY=0
    private lateinit var status:TextView
    private lateinit var modeLabel:TextView
    private lateinit var surface:Surface
    private val buttons=ArrayList<Button>()

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        optimizedLab=intent.getBooleanExtra(EXTRA_OPTIMIZED,false)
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
        root.addView(TextView(this).apply { text=if(optimizedLab)"40,000 × 40,000 · 최적화 혼합 Lab" else "40,000 × 40,000 · 혼합 채색·선화 Lab"; textSize=20f; setTextColor(Color.BLACK) })
        status=TextView(this).apply {
            text="준비 중"; contentDescription="mixed_lab_status"; setTextColor(Color.BLACK)
            textSize=12f
            // Status updates must not shift the drawing surface underneath a pen.
            setLines(4)
        }
        root.addView(status)
        modeLabel=TextView(this).apply { text="채색 모드"; contentDescription="mixed_lab_mode"; setTextColor(Color.BLACK) }
        root.addView(modeLabel)
        val toolbar=LinearLayout(this)
        fun button(label:String,desc:String,action:()->Unit) {
            val b=Button(this).apply {
                text=label; contentDescription=desc; setOnClickListener { if(ready && !busy && !disposed && !poisoned.get() && pending.isEmpty() && !surface.drawing) action() }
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
        root.addView(TextView(this).apply { text="실험용 채색·선화 저장 · 일반 Studio와 별개 · 통합 실행 취소 미지원 · 최대 8획 저장 대기"; setTextColor(Color.BLACK) })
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

    private fun updateButtons() {
        buttons.forEach { it.isEnabled=ready && !busy && !disposed && !poisoned.get() && pending.isEmpty() }
    }

    private data class FrameInfo(val bitmap:Bitmap,val detail:String)

    /** Worker-owned. The output bitmap is transferred only on a successful
     * render. Diagnostic pixel hashing runs behind the same worker, not UI. */
    private fun frame(s:MixedLabSession,ox:Int,oy:Int,sequence:Long,isCurrent:()->Boolean):FrameInfo {
        val start=SystemClock.elapsedRealtimeNanos()
        val bitmap=s.render(ox,oy,isCurrent)
        try {
            val renderMs=(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
            if(!isCurrent()) throw CancellationException("Superseded lab viewport")
            val pixels=IntArray(SIDE*SIDE)
            bitmap.getPixels(pixels,0,SIDE,0,0,SIDE,SIDE)
            val nonempty=pixels.count { (it ushr 24)!=0 }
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
            if(!isCurrent()) throw CancellationException("Superseded lab diagnostic")
            val cacheDetail=if(optimizedLab)" · restored ${s.restoredVectorTiles()}" else ""
            return FrameInfo(bitmap,"X $ox / Y $oy · pixels $nonempty · SHA $hash · blue $blue · ink $ink · saved $sequence · view ${renderMs.toInt()}ms$cacheDetail")
        } catch(t:Throwable) { bitmap.recycle();throw t }
    }

    private fun abort(e:Exception) {
        poisoned.set(true)
        runOnUiThread {
            if(!disposed) {
                busy=false;ready=false
                surface.cancelActive();updateButtons()
                val missing=(submitted.get()-committed.get()).coerceAtLeast(0)
                status.text="실패: ${e.message ?: e.javaClass.simpleName} · 저장 확인 ${committed.get()}획 · 결과 미확인 또는 대기 $missing 획 (기존 파일 보존, 재실행 필요)"
            }
        }
    }

    private fun submit(label:String) {
        if(busy || disposed || pending.isNotEmpty() || poisoned.get()) return
        val ox=originX;val oy=originY;val seq=committed.get()
        busy=true;updateButtons();status.text="$label 중"
        worker.execute {
            try {
                val directory=File(filesDir,if(optimizedLab)"bound-optimized-canvas.mixlab" else "bound-canvas.mixlab")
                val s=session ?: MixedLabSession.open(directory,optimized=optimizedLab).also { session=it }
                val result=frame(s,ox,oy,seq){true}
                runOnUiThread {
                    if(disposed) { result.bitmap.recycle();return@runOnUiThread }
                    surface.frame=result.bitmap;surface.invalidate()
                    busy=false;ready=true;updateButtons()
                    status.text="$label 완료 · ${result.detail}"
                }
            } catch(e:Exception) { abort(e) }
        }
    }

    /** Accept a detached bounded preview on the UI thread. Each accepted
     * record is committed once, in order, even if several renders coalesce.
     * A failed commit poisons the session; queued later edits are not applied
     * and the explicit unsaved count remains visible. */
    private fun submitStroke(selected:MixedLabSession.Mode,record:StrokeRecord,previewPath:Path):Boolean {
        if(!inputAllowed() || pendingPointCount+record.rawPoints.size>MAX_PENDING_POINTS) return false
        val sequence=submitted.incrementAndGet()
        pending+=Pending(sequence,Path(previewPath),record.style.colorArgb.toInt(),record.rawPoints.size)
        updateButtons();status.text="획 저장 대기 ${pending.size} · 저장 완료 ${committed.get()}"
        val ox=originX;val oy=originY
        worker.execute {
            if(poisoned.get()) return@execute
            try {
                val s=checkNotNull(session)
                val start=SystemClock.elapsedRealtimeNanos()
                s.append(selected,record)
                committed.set(sequence)
                val editMs=(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
                // The next queued edit will produce a canonical frame containing
                // both edits. Do not hash or rasterize intermediate snapshots.
                if(submitted.get()!=sequence) return@execute
                val result=try {
                    frame(s,ox,oy,sequence){submitted.get()==sequence && !poisoned.get()}
                } catch(e:CancellationException) {
                    if(submitted.get()!=sequence) return@execute else throw e
                }
                runOnUiThread {
                    if(disposed || sequence<visibleSequence) { result.bitmap.recycle();return@runOnUiThread }
                    surface.frame=result.bitmap;visibleSequence=sequence
                    pending.removeAll { it.sequence<=sequence }
                    surface.invalidate();updateButtons()
                    status.text=if(pending.isEmpty()) "획 저장 완료 · ${result.detail} · points ${record.rawPoints.size} · edit ${editMs.toInt()}ms"
                        else "획 저장 대기 ${pending.size} · 저장 완료 ${committed.get()}"
                }
            } catch(e:Exception) { abort(e) }
        }
        return true
    }

    override fun onDestroy() {
        disposed=true
        surface.frame=null
        worker.execute {
            val closing=session
            try {
                closing?.close()
                if(optimizedLab && closing!=null) android.util.Log.i("ArtiumMixedLab","optimized lab healthy close")
            } finally {session=null}
        }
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
        val drawing:Boolean get()=pointer!=-1
        private var overflow=false
        private var pointLimit=8192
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
            // Preview in viewport document units, not screen coordinates,
            // so rotations and status changes preserve the actual stroke path.
            canvas.save()
            canvas.translate(b.left,b.top);canvas.scale(b.width()/SIDE,b.height()/SIDE)
            preview.strokeWidth=8f
            for(item in pending) { preview.color=item.color;canvas.drawPath(item.preview,preview) }
            preview.color=if(mode==MixedLabSession.Mode.RASTER) 0xff1976d2.toInt() else 0xff202124.toInt()
            if(pointer!=-1) canvas.drawPath(path,preview)
            canvas.restore();canvas.restore()
        }
        private fun add(event:MotionEvent,i:Int,h:Int?=null) {
            if(points.size>=pointLimit) { overflow=true; return }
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
            val vx=px-originX
            val vy=py-originY
            if(points.size==1) path.moveTo(vx,vy) else path.lineTo(vx,vy)
        }
        fun cancelActive() { points.clear();pointer=-1;path.reset();invalidate() }
        private fun reset()=cancelActive()
        override fun onTouchEvent(e:MotionEvent):Boolean {
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if(!inputAllowed() || !box().contains(e.x,e.y) ||
                        e.getToolType(0)==MotionEvent.TOOL_TYPE_ERASER) {
                        if(ready && !busy && !poisoned.get() && (pending.size>=MAX_PENDING || pendingPointCount>=MAX_PENDING_POINTS)) status.text="저장 대기 한도: 완료 후 다시 입력"
                        return false
                    }
                    reset(); pointer=e.getPointerId(0); overflow=false; pointLimit=minOf(8192,MAX_PENDING_POINTS-pendingPointCount); add(e,0)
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
                        if(!submitStroke(selected,record,path)) status.text="저장 대기 한도 초과: 새 획은 저장하지 않음"
                        reset()
                    } else { status.text="획 길이 한도 초과: 저장하지 않음"; reset() }
                }
                MotionEvent.ACTION_CANCEL -> if(drawing) reset()
            }
            invalidate()
            return true
        }
    }
    companion object {
        const val EXTRA_OPTIMIZED="optimized"
        private const val MAX_PENDING=8
        private const val MAX_PENDING_POINTS=32_768
        private const val DOC=MixedLabSession.DOCUMENT_SIDE
        private const val SIDE=MixedLabSession.VIEW_SIDE
    }
}
