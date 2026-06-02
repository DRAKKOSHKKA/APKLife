package drakk.apklife.ru

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import kotlin.concurrent.thread

class ScheduleV2Fragment : Fragment() {

    private lateinit var groupName: String
    private lateinit var recyclerView: RecyclerView
    private lateinit var toolbar: Toolbar
    private lateinit var collapsingToolbar: CollapsingToolbarLayout
    private lateinit var fabCalls: ExtendedFloatingActionButton
    private lateinit var swipeRefresh: androidx.swiperefreshlayout.widget.SwipeRefreshLayout
    private lateinit var btnPrevWeek: View
    private lateinit var btnNextWeek: View
    
    private val repository = ScheduleRepository()
    private val scheduleItems = mutableListOf<ScheduleItem>()
    private lateinit var adapter: ScheduleAdapter

    private var currentWeekId: Int? = null
    private var prevWeekId: Int? = null
    private var nextWeekId: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        groupName = arguments?.getString(ARG_GROUP_NAME) ?: ""
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_schedule_v2, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        recyclerView = view.findViewById(R.id.schedule_recycler)
        toolbar = view.findViewById(R.id.toolbar)
        collapsingToolbar = view.findViewById(R.id.collapsing_toolbar)
        fabCalls = view.findViewById(R.id.fab_calls)
        swipeRefresh = view.findViewById(R.id.schedule_swipe_refresh)
        btnPrevWeek = view.findViewById(R.id.btn_prev_week)
        btnNextWeek = view.findViewById(R.id.btn_next_week)

        collapsingToolbar.title = groupName
        toolbar.setNavigationIcon(R.drawable.ic_back)
        toolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }

        btnPrevWeek.setOnClickListener {
            prevWeekId?.let { loadSchedule(it) }
        }
        
        btnNextWeek.setOnClickListener {
            nextWeekId?.let { loadSchedule(it) }
        }

        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        adapter = ScheduleAdapter(scheduleItems)
        recyclerView.adapter = adapter

        fabCalls.setOnClickListener {
            CallScheduleDialogFragment().show(childFragmentManager, "calls")
        }

        swipeRefresh.setOnRefreshListener {
            loadSchedule(currentWeekId)
        }

        loadSchedule()
    }

    private fun loadSchedule(weekId: Int? = null) {
        swipeRefresh.isRefreshing = true
        thread {
            try {
                val result = repository.getSchedule(groupName, weekId)
                
                activity?.runOnUiThread {
                    if (result != null) {
                        currentWeekId = result.currentWeekId
                        prevWeekId = result.prevWeekId
                        nextWeekId = result.nextWeekId
                        
                        collapsingToolbar.title = "$groupName (${result.academicWeek} нед.)"
                        
                        btnPrevWeek.isEnabled = prevWeekId != null
                        btnPrevWeek.alpha = if (prevWeekId != null) 1f else 0.3f
                        btnNextWeek.isEnabled = nextWeekId != null
                        btnNextWeek.alpha = if (nextWeekId != null) 1f else 0.3f
                        
                        val items = mutableListOf<ScheduleItem>()
                        val scheduleMap = result.schedule
                        
                        val sortedDates = scheduleMap.keys.toMutableList()
                        sortedDates.sortBy { it.split(".").reversed().joinToString("") }

                        if (sortedDates.isEmpty()) {
                            items.add(ScheduleItem.Empty)
                        } else {
                            for (date in sortedDates) {
                                items.add(ScheduleItem.Header(date))
                                val lessons = scheduleMap[date] ?: emptyList()
                                for (lesson in lessons) {
                                    items.add(ScheduleItem.LessonItem(
                                        period = lesson.period,
                                        time = lesson.time,
                                        subject = lesson.subject,
                                        teacher = lesson.teacher,
                                        room = lesson.room
                                    ))
                                }
                            }
                        }

                        scheduleItems.clear()
                        scheduleItems.addAll(items)
                        adapter.notifyDataSetChanged()
                    } else {
                        // Error handling
                        Log.e("ScheduleV2", "Failed to resolve group: $groupName")
                    }
                    swipeRefresh.isRefreshing = false
                }
            } catch (e: Exception) {
                Log.e("ScheduleV2", "Failed to load schedule", e)
                activity?.runOnUiThread {
                    swipeRefresh.isRefreshing = false
                }
            }
        }
    }

    companion object {
        private const val ARG_GROUP_NAME = "group_name"

        fun newInstance(groupName: String) = ScheduleV2Fragment().apply {
            arguments = Bundle().apply {
                putString(ARG_GROUP_NAME, groupName)
            }
        }
    }
}

sealed class ScheduleItem {
    data class Header(val date: String) : ScheduleItem()
    data class LessonItem(
        val period: String,
        val time: String,
        val subject: String,
        val teacher: String,
        val room: String
    ) : ScheduleItem()
    object Empty : ScheduleItem()
}

class ScheduleAdapter(private val items: List<ScheduleItem>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    
    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_LESSON = 1
        private const val TYPE_EMPTY = 2
    }

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is ScheduleItem.Header -> TYPE_HEADER
            is ScheduleItem.LessonItem -> TYPE_LESSON
            is ScheduleItem.Empty -> TYPE_EMPTY
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(inflater.inflate(R.layout.item_day_header_v2, parent, false))
            TYPE_EMPTY -> EmptyViewHolder(inflater.inflate(R.layout.item_empty_schedule, parent, false))
            else -> LessonViewHolder(inflater.inflate(R.layout.item_lesson_v2, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder is HeaderViewHolder && item is ScheduleItem.Header) {
            holder.textDay.text = item.date
        } else if (holder is LessonViewHolder && item is ScheduleItem.LessonItem) {
            holder.textPeriod.text = item.period
            holder.textTime.text = item.time.replace(" - ", "\n")
            holder.textSubject.text = item.subject
            holder.textTeacher.text = item.teacher
            holder.textRoom.text = item.room
            holder.textRoom.visibility = if (item.room.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    override fun getItemCount() = items.size

    class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val textDay: android.widget.TextView = view.findViewById(R.id.text_day_header)
    }

    class LessonViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val textPeriod: android.widget.TextView = view.findViewById(R.id.text_period)
        val textTime: android.widget.TextView = view.findViewById(R.id.text_time)
        val textSubject: android.widget.TextView = view.findViewById(R.id.text_subject)
        val textTeacher: android.widget.TextView = view.findViewById(R.id.text_teacher)
        val textRoom: android.widget.TextView = view.findViewById(R.id.text_room)
    }
    
    class EmptyViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
