package drakk.apklife.ru

import com.chaquo.python.Python
import com.chaquo.python.PyObject

class ScheduleRepository {

    fun getSchedule(groupName: String, weekId: Int? = null): ScheduleResult? {
        val py = Python.getInstance()
        val utils = py.getModule("services.utils_schedule")
        
        // 1. Get group info
        val entityResult = utils.callAttr("get_group_info", groupName).asList()
        val entityInfo = entityResult[0] ?: return null
        
        // 2. Get week id if not provided
        val activeWeekId = weekId ?: utils.callAttr("get_current_week").toInt()
        
        // 3. Fetch schedule
        val scheduleResult = utils.callAttr("get_schedule", activeWeekId, entityInfo).asList()
        
        val pySchedule = scheduleResult[0].asMap()
        val daysList = scheduleResult[1].asList()
        val prevWeekId = if (scheduleResult[2] == null) null else scheduleResult[2].toInt()
        val nextWeekId = if (scheduleResult[3] == null) null else scheduleResult[3].toInt()
        
        val scheduleMap = mutableMapOf<String, List<Lesson>>()
        
        // Python schedule is dict[str, list[list[Lesson]]]
        for (entry in pySchedule.entries) {
            val day = entry.key.toString()
            val periods = entry.value.asList()
            val lessons = mutableListOf<Lesson>()
            
            // In Python, it's list of periods, each period is a list of lessons (subgroups)
            for (i in 0 until periods.size) {
                val subgroupLessons = periods[i].asList()
                for (j in 0 until subgroupLessons.size) {
                    val lessonPy = subgroupLessons[j].asMap()
                    lessons.add(Lesson(
                        period = (i + 1).toString(),
                        time = lessonPy[PyObject.fromJava("time")]?.toString() ?: "",
                        subject = lessonPy[PyObject.fromJava("subject")]?.toString() ?: "---",
                        teacher = lessonPy[PyObject.fromJava("teacher")]?.toString() ?: "",
                        room = lessonPy[PyObject.fromJava("room")]?.toString() ?: ""
                    ))
                }
            }
            scheduleMap[day] = lessons
        }
        
        val academicWeek = utils.callAttr("get_academic_week_number", activeWeekId).toInt()

        return ScheduleResult(
            schedule = scheduleMap,
            daysList = daysList.map { it.toString() },
            currentWeekId = activeWeekId,
            academicWeek = academicWeek,
            prevWeekId = prevWeekId,
            nextWeekId = nextWeekId
        )
    }

    data class ScheduleResult(
        val schedule: Map<String, List<Lesson>>,
        val daysList: List<String>,
        val currentWeekId: Int,
        val academicWeek: Int,
        val prevWeekId: Int?,
        val nextWeekId: Int?
    )

    data class Lesson(
        val period: String,
        val time: String,
        val subject: String,
        val teacher: String,
        val room: String
    )
}
