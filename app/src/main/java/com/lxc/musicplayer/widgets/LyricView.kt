package com.lxc.musicplayer.widgets

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.TypedArray
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import com.lxc.musicplayer.R
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class LyricView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface OnPlayerClickListener {
        fun onPlayerClicked(progress: Long, content: String)
    }

    // ── constants ──
    private var mHintColor = 0
    private var mDefaultColor = 0
    private var mHighLightColor = 0
    private var mTextAlign = CENTER

    private var mLineCount = 0
    private var mTextSize = 0
    private var mLineHeight = 0f
    private var mLyricInfo: LyricInfo? = null
    private var mDefaultHint = "暂无歌词"
    private var mMaxLength = 0

    private lateinit var mTextPaint: TextPaint
    private lateinit var mBtnPlayPaint: Paint
    private lateinit var mLinePaint: Paint
    private lateinit var mTimerPaint: Paint

    private var mBitmap: Bitmap? = null
    private var mFling = false
    private var mFlingAnimator: ValueAnimator? = null
    private var mScrollY = 0f
    private var mLineSpace = 0f
    private var mIsShade = false
    private var mShaderWidth = 0f
    private var mCurrentPlayLine = 0
    private var mShowIndicator = false

    private var mVelocityTracker: VelocityTracker? = null
    private var mVelocity = 0f
    private var mDownX = 0f
    private var mDownY = 0f
    private var mLastScrollY = 0f
    private var mUserTouch = false
    private var mMaxVelocity = 0
    private var mLineNumberUnderIndicator = 0
    private val mBtnPlayRect = Rect()
    private lateinit var mTimerRect: Rect
    private val mDefaultTime = "00:00"

    private var mLineColor = Color.parseColor("#EFEFEF")
    private var mBtnColor = Color.parseColor("#EFEFEF")

    // fixed: precomputed StaticLayouts instead of creating in onDraw
    private val mStaticLayouts = mutableListOf<StaticLayout>()
    private var mEnableLineFeed = false
    private val mLineFeedRecord = mutableListOf<Int>()
    private var mExtraHeight = 0
    private var mTextHeight = 0

    private var mPlayable = false
    private var mSliding = false
    private var mTouchable = true
    private var mClickListener: OnPlayerClickListener? = null

    // fixed: use View's own postDelayed instead of deprecated Handler
    private val hideIndicatorAction = Runnable {
        setUserTouch(false)
        invalidateView()
        postDelayed(scrollBackAction, 1200)
    }
    private val scrollBackAction = Runnable {
        smoothScrollTo(measureCurrentScrollY(mCurrentPlayLine))
        invalidateView()
    }

    init {
        mMaxVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity
        if (attrs != null) {
            val ta: TypedArray = context.obtainStyledAttributes(attrs, R.styleable.LyricView)
            mIsShade = ta.getBoolean(R.styleable.LyricView_fadeInFadeOut, false)
            mDefaultHint = ta.getString(R.styleable.LyricView_hint)
                ?: resources.getString(R.string.lyric_default_hint)
            mHintColor = ta.getColor(R.styleable.LyricView_hintColor, Color.parseColor("#FFFFFF"))
            mDefaultColor = ta.getColor(R.styleable.LyricView_textColor, Color.parseColor("#8D8D8D"))
            mHighLightColor = ta.getColor(R.styleable.LyricView_highlightColor, Color.parseColor("#FFFFFF"))
            mTextSize = ta.getDimensionPixelSize(R.styleable.LyricView_textSize,
                getRawSize(TypedValue.COMPLEX_UNIT_SP, DEFAULT_TEXT_SIZE_SP).toInt())
            mTextAlign = ta.getInt(R.styleable.LyricView_textAlign, CENTER)
            mMaxLength = ta.getDimensionPixelSize(R.styleable.LyricView_maxLength,
                getRawSize(TypedValue.COMPLEX_UNIT_DIP, DEFAULT_MAX_LENGTH_DP).toInt())
            mLineSpace = ta.getDimension(R.styleable.LyricView_lineSpace,
                getRawSize(TypedValue.COMPLEX_UNIT_DIP, DEFAULT_LINE_SPACE_DP)).toFloat()
            mBitmap = BitmapFactory.decodeResource(resources, R.drawable.ic_lyric_play)
            ta.recycle()
        }
        initPaint()
        initBounds()
    }

    private fun initPaint() {
        mTextPaint = TextPaint().apply {
            isDither = true
            isAntiAlias = true
            textAlign = when (mTextAlign) {
                LEFT -> Paint.Align.LEFT
                CENTER -> Paint.Align.CENTER
                RIGHT -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
        }
        mBtnPlayPaint = Paint().apply {
            isDither = true
            isAntiAlias = true
            color = mBtnColor
            style = Paint.Style.FILL_AND_STROKE
        }
        mLinePaint = Paint().apply {
            isDither = true
            isAntiAlias = true
            color = mLineColor
            alpha = 64
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        mTimerPaint = Paint().apply {
            isDither = true
            isAntiAlias = true
            color = Color.WHITE
            textAlign = Paint.Align.RIGHT
            textSize = getRawSize(TypedValue.COMPLEX_UNIT_SP, INDICATOR_TIME_TEXT_SIZE)
        }
    }

    private fun initBounds() {
        setRawTextSize(mTextSize.toFloat())
        mLineSpace = getRawSize(TypedValue.COMPLEX_UNIT_DIP, mLineSpace)
        measureLineHeight()
        mTimerRect = Rect()
        mTimerPaint.getTextBounds(mDefaultTime, 0, mDefaultTime.length, mTimerRect)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val iconSize = getRawSize(TypedValue.COMPLEX_UNIT_SP, INDICATOR_ICON_PLAY_WIDTH)
        val iconMargin = getRawSize(TypedValue.COMPLEX_UNIT_DIP, INDICATOR_ICON_PLAY_MARGIN_LEFT)
        mBtnPlayRect.set(
            iconMargin.toInt(),
            (height * 0.5f - iconSize * 0.5f).toInt(),
            (iconSize + iconMargin).toInt(),
            (height * 0.5f + iconSize * 0.5f).toInt()
        )
        mShaderWidth = width * 0.4f
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                mDownX = x
                mDownY = y
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(x - mDownX) < abs(y - mDownY)) {
                    parent.requestDisallowInterceptTouchEvent(true)
                } else {
                    parent.requestDisallowInterceptTouchEvent(false)
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!mTouchable) return super.onTouchEvent(event)
        if (mVelocityTracker == null) mVelocityTracker = VelocityTracker.obtain()
        mVelocityTracker?.addMovement(event)
        when (event.action) {
            MotionEvent.ACTION_CANCEL -> releaseVelocityTracker()
            MotionEvent.ACTION_DOWN -> actionDown(event)
            MotionEvent.ACTION_MOVE -> actionMove(event)
            MotionEvent.ACTION_UP -> actionUp(event)
        }
        invalidateView()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val info = mLyricInfo
        if (info != null && info.songLines.isNotEmpty()) {
            if (mShowIndicator) drawIndicator(canvas)

            val lineMargin = getRawSize(TypedValue.COMPLEX_UNIT_DIP, INDICATOR_LINE_MARGIN)
            for (i in 0 until mLineCount) {
                val x = when (mTextAlign) {
                    LEFT -> INDICATOR_ICON_PLAY_MARGIN_LEFT + lineMargin + mBtnPlayRect.width()
                    CENTER -> width / 2f
                    RIGHT -> width - lineMargin * 2 - mTimerRect.width() - INDICATOR_ICON_PLAY_MARGIN_LEFT
                    else -> width / 2f
                }

                val y: Float = if (mEnableLineFeed && i > 0) {
                    height * 0.5f + i * mLineHeight - mScrollY + mLineFeedRecord[i - 1]
                } else {
                    height * 0.5f + i * mLineHeight - mScrollY
                }
                if (y < 0) continue
                if (y > height) break

                val isHighlight = (i == mCurrentPlayLine - 1)
                mTextPaint.color = when {
                    isHighlight -> mHighLightColor
                    i == mLineNumberUnderIndicator && mShowIndicator -> Color.LTGRAY
                    else -> mDefaultColor
                }

                if (mIsShade && (y > height - mShaderWidth || y < mShaderWidth)) {
                    mTextPaint.alpha = if (y < mShaderWidth) {
                        (26 + (23000f * y / mShaderWidth * 0.01f)).toInt()
                    } else {
                        (26 + (23000f * (height - y) / mShaderWidth * 0.01f)).toInt()
                    }
                } else {
                    mTextPaint.alpha = 255
                }

                // 高亮行放大 1.08x，其余保持原大小
                val scale = if (isHighlight) 1.08f else 1.0f

                // fixed: use precomputed StaticLayout or simple drawText
                if (mEnableLineFeed && i < mStaticLayouts.size) {
                    canvas.save()
                    canvas.translate(x, y)
                    if (isHighlight) canvas.scale(scale, scale, 0f, 0f)
                    mStaticLayouts[i].draw(canvas)
                    canvas.restore()
                } else {
                    canvas.save()
                    if (isHighlight) canvas.scale(scale, scale, x, y)
                    canvas.drawText(info.songLines[i].content, x, y, mTextPaint)
                    canvas.restore()
                }
            }
        } else {
            mTextPaint.color = mHintColor
            mTextPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(mDefaultHint, width / 2f, height / 2f, mTextPaint)
        }
    }

    // ── public API ──

    fun setOnPlayerClickListener(listener: OnPlayerClickListener?) { mClickListener = listener }

    fun setAlignment(alignment: Int) { mTextAlign = alignment }

    fun setCurrentTimeMillis(current: Long) { scrollToCurrentTimeMillis(current) }

    fun setLyricFile(file: java.io.File) {
        if (file.exists()) {
            setLyricInfo(LyricParseUtils.parseFile(file))
        }
    }

    fun setLyricContent(lyricText: String?) {
        if (!lyricText.isNullOrBlank()) {
            setLyricInfo(LyricParseUtils.parseText(lyricText))
        } else {
            mLyricInfo = null
            mDefaultHint = context.getString(R.string.lyric_default_hint)
            invalidateView()
        }
    }

    private fun setLyricInfo(info: LyricInfo?) {
        // fixed: clear precomputed data first
        mStaticLayouts.clear()
        mLineFeedRecord.clear()
        mEnableLineFeed = false
        mExtraHeight = 0

        mLyricInfo = info
        if (info != null && info.songLines.isNotEmpty()) {
            mLineCount = info.songLines.size
            // precompute StaticLayouts
            for (i in 0 until mLineCount) {
                val sl = StaticLayout.Builder.obtain(
                    info.songLines[i].content, 0, info.songLines[i].content.length,
                    mTextPaint, getRawSize(TypedValue.COMPLEX_UNIT_DIP, DEFAULT_MAX_LENGTH_DP).toInt()
                ).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1f)
                    .setIncludePad(false)
                    .build()
                mStaticLayouts.add(sl)
                if (sl.lineCount > 1) {
                    mEnableLineFeed = true
                    mExtraHeight += (sl.lineCount - 1) * mTextHeight
                }
                mLineFeedRecord.add(mExtraHeight)
            }
        } else {
            mDefaultHint = context.getString(R.string.lyric_default_hint)
        }
        invalidateView()
    }

    fun reset(hint: String) {
        mDefaultHint = hint
        resetView()
    }

    fun setTouchable(touchable: Boolean) { mTouchable = touchable }

    fun setIndicatorShow(show: Boolean) { mShowIndicator = show }

    fun setTextSize(progress: Int) { setRawTextSize((progress * 0.2 + 35).toFloat()) }

    fun setHighLightTextColor(color: Int) {
        mHighLightColor = color
        invalidateView()
    }

    // ── private helpers ──

    private fun actionDown(event: MotionEvent) {
        removeCallbacks(hideIndicatorAction)
        removeCallbacks(scrollBackAction)
        mLastScrollY = mScrollY
        mDownX = event.x
        mDownY = event.y
        mFlingAnimator?.cancel()
        mFlingAnimator = null
        setUserTouch(true)
    }

    private fun actionMove(event: MotionEvent) {
        if (!scrollable()) return
        mVelocityTracker?.computeCurrentVelocity(1000, mMaxVelocity.toFloat())
        mScrollY = mLastScrollY + mDownY - event.y
        mVelocity = mVelocityTracker?.yVelocity ?: 0f
        measureCurrentLine()
    }

    private fun actionUp(event: MotionEvent) {
        releaseVelocityTracker()
        removeCallbacks(hideIndicatorAction)
        removeCallbacks(scrollBackAction)
        postDelayed(hideIndicatorAction, 2400)

        if (!scrollable()) return
        if (overScrolled() && mScrollY < 0) {
            smoothScrollTo(0f); return
        }
        if (overScrolled()) {
            smoothScrollTo(mLineHeight * (mLineCount - 1) +
                    (mLineFeedRecord.getOrElse(mLineCount - 1) { 0 }) +
                    (if (mEnableLineFeed) mTextHeight else 0).toFloat())
            return
        }
        if (abs(mVelocity) > THRESHOLD_Y_VELOCITY) {
            doFlingAnimator(mVelocity); return
        }
        if (mShowIndicator && clickPlayer(event)) {
            if (mLineNumberUnderIndicator != mCurrentPlayLine) {
                mShowIndicator = false
                setUserTouch(false)
                val line = mLyricInfo?.songLines?.getOrNull(mLineNumberUnderIndicator) ?: return
                mClickListener?.onPlayerClicked(line.start, line.content)
            }
        }
    }

    private fun overScrolled(): Boolean {
        if (!scrollable()) return false
        val lastExtra = mLineFeedRecord.getOrElse(mLineCount - 1) { 0 }
        val extra = if (mEnableLineFeed) mTextHeight else 0
        return mScrollY > mLineHeight * (mLineCount - 1) + lastExtra + extra || mScrollY < 0
    }

    private fun scrollable(): Boolean {
        return mLyricInfo != null && mLyricInfo!!.songLines.isNotEmpty()
    }

    private fun setUserTouch(touch: Boolean) {
        mUserTouch = touch
        mShowIndicator = touch
    }

    private fun releaseVelocityTracker() {
        mVelocityTracker?.recycle()
        mVelocityTracker = null
    }

    private fun doFlingAnimator(velocity: Float) {
        val distance = (velocity / abs(velocity) * (abs(velocity) * SLIDE_COEFFICIENT))
        val maxScroll = mLineHeight * (mLineCount - 1) +
                (mLineFeedRecord.getOrElse(mLineCount - 1) { 0 }) +
                (if (mEnableLineFeed) mTextHeight else 0)
        val to = min(max(0f, mScrollY - distance), maxScroll)

        mFlingAnimator = ValueAnimator.ofFloat(mScrollY, to).apply {
            addUpdateListener { anim ->
                mScrollY = anim.animatedValue as Float
                measureCurrentLine()
                invalidateView()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    mVelocity = 0f; mFling = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    mFling = false
                }
            })
            duration = FLING_ANIMATOR_DURATION
            interpolator = DecelerateInterpolator()
            start()
        }
    }

    private fun smoothScrollTo(toY: Float) {
        ValueAnimator.ofFloat(mScrollY, toY).apply {
            addUpdateListener { anim ->
                mScrollY = anim.animatedValue as Float
                invalidateView()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    mFling = false
                    measureCurrentLine()
                    invalidateView()
                }
                override fun onAnimationStart(animation: Animator) { mFling = true }
            })
            duration = 640
            interpolator = OvershootInterpolator(0.5f)
            start()
        }
    }

    private fun measureCurrentLine() {
        val baseScrollY = mScrollY + mLineHeight * 0.5f
        if (mEnableLineFeed && mLyricInfo != null) {
            for (i in mLyricInfo!!.songLines.size downTo 0) {
                if (baseScrollY > measureCurrentScrollY(i) + mLineSpace * 0.2f) {
                    mLineNumberUnderIndicator = i - 1
                    break
                }
            }
        } else {
            mLineNumberUnderIndicator = (baseScrollY / mLineHeight).toInt()
        }
    }

    private fun measureCurrentScrollY(line: Int): Float {
        if (mEnableLineFeed && line > 1) {
            return (line - 1) * mLineHeight + (mLineFeedRecord.getOrElse(line - 1) { 0 })
        }
        return (line - 1) * mLineHeight
    }

    private fun scrollToCurrentTimeMillis(time: Long) {
        if (!scrollable()) return
        var position = 0
        val lines = mLyricInfo!!.songLines
        for (i in 0 until mLineCount) {
            val li = lines[i]
            if (li.start >= time) {
                position = if (i + 1 < lines.size && li.start == lines[i + 1].start) i - 1 else i
                break
            }
            if (i == mLineCount - 1) position = mLineCount
        }
        if (mCurrentPlayLine != position) {
            mCurrentPlayLine = position
            if (!mFling && !mUserTouch) {
                smoothScrollTo(measureCurrentScrollY(position))
            }
        }
    }

    private fun measureCurrentTime(): String {
        val format = DecimalFormat("00")
        val info = mLyricInfo ?: return mDefaultTime
        if (mLineCount <= 0) return mDefaultTime
        val idx = mLineNumberUnderIndicator
        return when {
            idx in 1 until mLineCount ->
                "${format.format(info.songLines[idx - 1].start / 1000 / 60)}:${format.format(info.songLines[idx - 1].start / 1000 % 60)}"
            idx >= mLineCount ->
                "${format.format(info.songLines[mLineCount - 1].start / 1000 / 60)}:${format.format(info.songLines[mLineCount - 1].start / 1000 % 60)}"
            else ->
                "${format.format(info.songLines[0].start / 1000 / 60)}:${format.format(info.songLines[0].start / 1000 % 60)}"
        }
    }

    private fun drawIndicator(canvas: Canvas) {
        val bitmap = mBitmap ?: return
        // play button icon
        val playRect = Rect(
            measuredWidth - bitmap.width,
            (measuredHeight * 0.5f - bitmap.height * 0.5f).toInt(),
            measuredWidth,
            (measuredHeight * 0.5f + bitmap.height * 0.5f).toInt()
        )
        canvas.drawBitmap(bitmap, playRect.left.toFloat(), playRect.top.toFloat(), mBtnPlayPaint)

        // separator line
        val lineMargin = getRawSize(TypedValue.COMPLEX_UNIT_DIP, INDICATOR_LINE_MARGIN)
        val timeMargin = getRawSize(TypedValue.COMPLEX_UNIT_DIP, INDICATOR_TIME_MARGIN_RIGHT)
        val yCoord = playRect.left.toFloat() +
                sqrt((playRect.width() * playRect.width() - playRect.width() * playRect.width() * 0.25f).toDouble()).toFloat()
        val remainWidth = playRect.right - yCoord

        val linePath = Path().apply {
            moveTo(playRect.left - lineMargin - remainWidth, measuredHeight * 0.5f)
            lineTo(mTimerRect.width() + timeMargin + lineMargin, height * 0.5f)
        }
        canvas.drawPath(linePath, mLinePaint)

        // time text
        canvas.drawText(
            measureCurrentTime(),
            mTimerRect.width() + timeMargin,
            (height + mTimerRect.height()) * 0.5f,
            mTimerPaint
        )
    }

    private fun clickPlayer(event: MotionEvent): Boolean {
        val margin = INDICATOR_ICON_PLAY_MARGIN_LEFT
        val r = mBtnPlayRect
        if (mDownX > (r.left - margin) && mDownX < (r.right + margin) &&
            mDownY > (r.top - margin) && mDownY < (r.bottom + margin)) {
            val ux = event.x; val uy = event.y
            return ux > (r.left - margin) && ux < (r.right + margin) &&
                    uy > (r.top - margin) && uy < (r.bottom + margin)
        }
        return false
    }

    private fun setRawTextSize(size: Float) {
        if (size != mTextPaint.textSize) {
            mTextPaint.textSize = size
            measureLineHeight()
            mScrollY = measureCurrentScrollY(mCurrentPlayLine)
            // fixed: rebuild precomputed layouts when text size changes
            rebuildStaticLayouts()
            invalidateView()
        }
    }

    private fun rebuildStaticLayouts() {
        val info = mLyricInfo ?: return
        mStaticLayouts.clear()
        mLineFeedRecord.clear()
        mEnableLineFeed = false
        mExtraHeight = 0
        for (i in 0 until mLineCount) {
            val sl = StaticLayout.Builder.obtain(
                info.songLines[i].content, 0, info.songLines[i].content.length,
                mTextPaint, getRawSize(TypedValue.COMPLEX_UNIT_DIP, DEFAULT_MAX_LENGTH_DP).toInt()
            ).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .build()
            mStaticLayouts.add(sl)
            if (sl.lineCount > 1) {
                mEnableLineFeed = true
                mExtraHeight += (sl.lineCount - 1) * mTextHeight
            }
            mLineFeedRecord.add(mExtraHeight)
        }
    }

    private fun measureLineHeight() {
        val bound = Rect()
        mTextPaint.getTextBounds(mDefaultHint, 0, mDefaultHint.length, bound)
        mTextHeight = bound.height()
        mLineHeight = (mTextHeight + mLineSpace).toFloat()
    }

    private fun invalidateView() {
        if (android.os.Looper.getMainLooper() == android.os.Looper.myLooper()) {
            invalidate()
        } else {
            postInvalidate()
        }
    }

    private fun resetView() {
        mCurrentPlayLine = 0
        mLyricInfo = null
        mStaticLayouts.clear()
        mLineFeedRecord.clear()
        mEnableLineFeed = false
        mExtraHeight = 0
        invalidateView()
        mLineCount = 0
        mScrollY = 0f
    }

    private fun getRawSize(unit: Int, value: Float): Float {
        val r = context.resources ?: return value
        return TypedValue.applyDimension(unit, value, r.displayMetrics)
    }

    companion object {
        const val LEFT = 0
        const val CENTER = 1
        const val RIGHT = 2

        private const val SLIDE_COEFFICIENT = 0.2f
        private const val FLING_ANIMATOR_DURATION = 420L
        private const val THRESHOLD_Y_VELOCITY = 1600

        private const val INDICATOR_ICON_PLAY_MARGIN_LEFT = 7f  // dp
        private const val INDICATOR_ICON_PLAY_WIDTH = 15f        // sp
        private const val INDICATOR_LINE_MARGIN = 10f            // dp
        private const val INDICATOR_TIME_TEXT_SIZE = 10f         // sp
        private const val INDICATOR_TIME_MARGIN_RIGHT = 2f       // dp

        private const val DEFAULT_TEXT_SIZE_SP = 16f
        private const val DEFAULT_MAX_LENGTH_DP = 300f
        private const val DEFAULT_LINE_SPACE_DP = 25f
    }
}
