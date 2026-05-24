package com.lxc.musicplayer.widgets

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import com.lxc.musicplayer.R
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min
import kotlin.math.sqrt

class PlayPauseView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var mRadius = 0
    private var mRectWidth = 0f
    private var mRectHeight = 0f
    private var mRectLT = 0
    private var mBorderWidth = 0f
    private var mGapWidth = 0f
    private var mProgress = 1f // 0=play, 1=pause
    private var mPadding = 0f
    private var mAnimDuration = 200
    private var isPlaying = false
    private var isLoading = false
    private var hasProgress = false
    private var startAngle = -90f
    private var sweepAngle = 120f
    private var newAngle = 0f

    private var mBgColor = Color.WHITE
    private var mBtnColor = Color.BLACK
    private var mLoadingColor = Color.parseColor("#e91e63")
    private var mDirection = Direction.POSITIVE

    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.FILL
    }
    private val mRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val mProgressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#809E9E9E")
    }
    private val mLeftPath = Path()
    private val mRightPath = Path()
    private val mRect = Rect()
    private val mRingRect = RectF()
    private val mProgressRect = RectF()

    // Fixed: hold animator instances as members to prevent leaks
    private var loadingAnimator: ValueAnimator? = null
    private var playPauseAnimator: ValueAnimator? = null
    private var playPauseListener: PlayPauseListener? = null

    init {
        if (attrs != null) {
            val ta: TypedArray = context.obtainStyledAttributes(attrs, R.styleable.PlayPauseView)
            mBgColor = ta.getColor(R.styleable.PlayPauseView_bg_color, Color.WHITE)
            mBtnColor = ta.getColor(R.styleable.PlayPauseView_btn_color, Color.BLACK)
            mGapWidth = ta.getDimension(R.styleable.PlayPauseView_gap_width, 0f)
            mBorderWidth = ta.getDimension(R.styleable.PlayPauseView_border_width, 2f)
            mDirection = if (ta.getInt(R.styleable.PlayPauseView_anim_direction, Direction.POSITIVE.value) == Direction.NEGATIVE.value)
                Direction.NEGATIVE else Direction.POSITIVE
            mPadding = ta.getFloat(R.styleable.PlayPauseView_space_padding, 0f)
            mAnimDuration = ta.getInt(R.styleable.PlayPauseView_anim_duration, 200)
            hasProgress = ta.getBoolean(R.styleable.PlayPauseView_hasProgress, false)
            mLoadingColor = ta.getColor(R.styleable.PlayPauseView_loadingColor, Color.parseColor("#e91e63"))
            ta.recycle()
        }
        mRingPaint.color = mLoadingColor
        mRingPaint.strokeWidth = mBorderWidth
        isClickable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        if (widthMode == MeasureSpec.EXACTLY || widthMode == MeasureSpec.AT_MOST) {
            val size = min(w, h)
            setMeasuredDimension(size, size)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        initValues(w)
    }

    private fun initValues(viewSize: Int) {
        mRadius = viewSize / 2
        val pad = if (mPadding == 0f) mRadius / 3f else mPadding
        mPadding = if (pad > mRadius / sqrt(2.0) || pad < 0) mRadius / 3f else pad
        val space = (mRadius / sqrt(2.0) - mPadding).toFloat()
        mRectLT = (mRadius - space).toInt()
        val rectRB = (mRadius + space).toInt()
        mRect.set(mRectLT, mRectLT, rectRB, rectRB)

        val bw = mBorderWidth / 4
        mRingRect.set(bw, bw, viewSize - bw, viewSize - bw)
        mProgressRect.set(bw, bw, viewSize - bw, viewSize - bw)

        mRectWidth = 2 * space + 2
        mRectHeight = 2 * space + 2
        if (mGapWidth == 0f) mGapWidth = mRectWidth / 3
        mProgress = if (isPlaying) 0f else 1f
        if (mAnimDuration < 0) mAnimDuration = 200
        startAngle = -90f
        sweepAngle = 120f
        mRingPaint.strokeWidth = mBorderWidth / 2
        mProgressPaint.strokeWidth = mBorderWidth / 2
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        mLeftPath.rewind()
        mRightPath.rewind()

        mPaint.color = mBgColor
        canvas.drawCircle(mRadius.toFloat(), mRadius.toFloat(), mRadius.toFloat(), mPaint)

        if (hasProgress) {
            canvas.drawArc(mProgressRect, -90f, 360f, false, mProgressPaint)
        }
        if (mBorderWidth > 0) {
            if (isLoading) {
                canvas.drawArc(mRingRect, startAngle, sweepAngle, false, mRingPaint)
            } else {
                canvas.drawArc(mRingRect, -90f, newAngle, false, mRingPaint)
            }
        }

        val distance = mGapWidth * (1 - mProgress)
        val barWidth = mRectWidth / 2 - distance / 2
        val leftLeftTop = barWidth * mProgress
        val rightLeftTop = barWidth + distance
        val rightRightTop = 2 * barWidth + distance
        val rightRightBottom = rightRightTop - barWidth * mProgress

        mPaint.color = mBtnColor

        if (mDirection == Direction.NEGATIVE) {
            mLeftPath.apply {
                moveTo(mRectLT.toFloat(), mRectLT.toFloat())
                lineTo(leftLeftTop + mRectLT, mRectHeight + mRectLT)
                lineTo(barWidth + mRectLT, mRectHeight + mRectLT)
                lineTo(barWidth + mRectLT, mRectLT.toFloat())
                close()
            }
            mRightPath.apply {
                moveTo(rightLeftTop + mRectLT, mRectLT.toFloat())
                lineTo(rightLeftTop + mRectLT, mRectHeight + mRectLT)
                lineTo(rightRightBottom + mRectLT, mRectHeight + mRectLT)
                lineTo(rightRightTop + mRectLT, mRectLT.toFloat())
                close()
            }
        } else {
            mLeftPath.apply {
                moveTo(leftLeftTop + mRectLT, mRectLT.toFloat())
                lineTo(mRectLT.toFloat(), mRectHeight + mRectLT)
                lineTo(barWidth + mRectLT, mRectHeight + mRectLT)
                lineTo(barWidth + mRectLT, mRectLT.toFloat())
                close()
            }
            mRightPath.apply {
                moveTo(rightLeftTop + mRectLT, mRectLT.toFloat())
                lineTo(rightLeftTop + mRectLT, mRectHeight + mRectLT)
                lineTo(rightLeftTop + mRectLT + barWidth, mRectHeight + mRectLT)
                lineTo(rightRightBottom + mRectLT, mRectLT.toFloat())
                close()
            }
        }

        canvas.save()
        canvas.translate(mRectHeight / 8f * mProgress, 0f)
        val progressVal = if (isPlaying) (1 - mProgress) else mProgress
        val corner = if (mDirection == Direction.NEGATIVE) -90f else 90f
        val rotation = if (isPlaying) corner * (1 + progressVal) else corner * progressVal
        canvas.rotate(rotation, mRadius.toFloat(), mRadius.toFloat())
        canvas.drawPath(mLeftPath, mPaint)
        canvas.drawPath(mRightPath, mPaint)
        canvas.restore()
    }

    fun play() {
        playPauseAnimator?.cancel()
        isPlaying = true
        playPauseAnimator = createPlayPauseAnimator().apply { start() }
    }

    fun pause() {
        playPauseAnimator?.cancel()
        isPlaying = false
        playPauseAnimator = createPlayPauseAnimator().apply { start() }
    }

    fun setLoading(loading: Boolean) {
        isLoading = loading
        if (loading) {
            startLoadingAnim()
        } else {
            stopLoadingAnim()
        }
        invalidate()
    }

    fun setProgress(progress: Float) {
        newAngle = (progress * 360)
        if (isLoading && progress > 0) isLoading = false
        postInvalidate()
    }

    fun setBgColor(color: Int) { mBgColor = color }
    fun setBtnColor(color: Int) { mBtnColor = color; invalidate() }

    fun setPlayPauseListener(listener: PlayPauseListener) {
        playPauseListener = listener
        setOnClickListener {
            if (isPlaying) {
                pause()
                playPauseListener?.onPause()
            } else {
                play()
                playPauseListener?.onPlay()
            }
        }
    }

    private fun startLoadingAnim() {
        loadingAnimator?.cancel()
        loadingAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            duration = 2000
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                sweepAngle = anim.animatedValue as Float
                if (sweepAngle >= 90) {
                    startAngle++
                    if (startAngle >= 360) startAngle = 0f
                }
                invalidate()
            }
            start()
        }
    }

    private fun stopLoadingAnim() {
        loadingAnimator?.cancel()
    }

    private fun createPlayPauseAnimator(): ValueAnimator {
        return ValueAnimator.ofFloat(if (isPlaying) 1f else 0f, if (isPlaying) 0f else 1f).apply {
            duration = mAnimDuration.toLong()
            addUpdateListener { anim ->
                mProgress = anim.animatedValue as Float
                invalidate()
            }
        }
    }

    interface PlayPauseListener {
        fun onPlay()
        fun onPause()
    }

    enum class Direction(val value: Int) {
        POSITIVE(1),
        NEGATIVE(2)
    }
}
