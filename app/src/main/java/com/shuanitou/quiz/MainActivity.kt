package com.shuanitou.quiz

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Android 15 起强制全屏，状态栏透明压在浅色页面上，图标要切成深色才看得见；
        // 老系统仍是深绿状态栏，保持白色图标
        val lightBars = android.os.Build.VERSION.SDK_INT >= 35
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
        // 内容整体缩到状态栏与底部导航区之间：把系统栏 insets 变成容器内边距，
        // 避免顶部时间/状态栏压住内容、底部留出导航手势区空白
        val container = findViewById<android.view.View>(R.id.container)
        ViewCompat.setOnApplyWindowInsetsListener(container) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        if (savedInstanceState == null) {
            show(HomeFragment())
        }
    }

    fun show(fragment: Fragment) {
        // 零动画：不做淡入淡出，新页面直接上屏
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(0, 0)
            .replace(R.id.container, fragment)
            .commit()
    }

    fun openSetup(mode: Mode) = show(SetupFragment.newInstance(mode))

    fun openQuiz() = show(QuizFragment())

    fun openResult() = show(ResultFragment())

    fun openWrongBook() = show(WrongBookFragment())

    fun openBrushedBook() = show(BrushedBookFragment())

    /** 题目详情压在当前页上面，返回时回到原来的成绩页 / 错题本 */
    fun openQuestionDetail(detail: QuestionDetailFragment) {
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(0, 0)
            .replace(R.id.container, detail)
            .addToBackStack("question-detail")
            .commit()
    }

    fun backHome() {
        show(HomeFragment())
    }

    /** 刷题模式下某道题判完，刷一下底部统计 */
    fun onAnswerChanged() {
        (supportFragmentManager.findFragmentById(R.id.container) as? QuizFragment)?.refreshStatus()
    }
}