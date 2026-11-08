package com.elotmanik.driverbreak.testing

/**
 * Finds Play services' location-off warning in `am stack list` output.
 *
 * The warning observed on API 37 is its own root task. A root task that also
 * contains the app is left alone: removing it would destroy the screen under test.
 */
internal object LocationOffWarning {
    const val ACTIVITY =
        "com.google.android.gms.location.settings.LocationOffWarningActivity"

    private val ROOT_TASK_ID = Regex("""(?:RootTask|Stack) id=(\d+)""")

    fun requireStackList(output: String): String {
        // API 37 prints "RootTask id=". API 30 prints "Stack id=". Anything else
        // means the command or the format changed, and removing a task would silently do nothing.
        check(output.contains("RootTask id=") || output.contains("Stack id=")) {
            "am stack list did not report RootTask id= or Stack id=. Output:\n${output.take(MAX_OUTPUT_CHARS)}"
        }
        return output
    }

    /**
     * Root task id of a visible warning, when that task does not also hold [appPackage].
     *
     * `am stack remove` on API 37 leaves the task listed with `visible=false`. Only a
     * visible task is covering the app. The activity name and `visible=true` are on the
     * same `taskId=` line.
     */
    fun warningRootTaskId(stackList: String, appPackage: String): String? {
        // "pkg/" matches the app component and not the test package "pkg.test/".
        val appComponent = "$appPackage/"
        var rootTaskId: String? = null
        var includesWarning = false
        var includesApp = false
        fun matchingRoot(): String? {
            val taskId = if (includesWarning && !includesApp) rootTaskId else null
            rootTaskId = null
            includesWarning = false
            includesApp = false
            return taskId
        }
        for (line in stackList.lineSequence()) {
            val root = ROOT_TASK_ID.find(line)
            if (root != null) {
                val found = matchingRoot()
                if (found != null) return found
                rootTaskId = root.groupValues[1]
            } else if (rootTaskId != null) {
                if (line.contains(ACTIVITY) && line.contains("visible=true")) {
                    includesWarning = true
                }
                if (line.contains(appComponent)) includesApp = true
            }
        }
        return matchingRoot()
    }

    /**
     * One resumed-activity line from `dumpsys activity activities`.
     * API 31+ prints `topResumedActivity=ActivityRecord{... u0 pkg/.Activity t12}`.
     * API 30 prints `mResumedActivity: ActivityRecord{... u0 pkg/.Activity t12}`.
     */
    fun resumedLine(dump: String): String? {
        val lines = dump.lineSequence()
        return lines.firstOrNull { it.contains("topResumedActivity=") }
            ?: lines.firstOrNull { it.contains("mResumedActivity:") }
    }

    fun isAppResumed(topResumedLine: String?, appPackage: String): Boolean {
        return topResumedLine != null && topResumedLine.contains("$appPackage/")
    }

    private const val MAX_OUTPUT_CHARS = 2_000
}
