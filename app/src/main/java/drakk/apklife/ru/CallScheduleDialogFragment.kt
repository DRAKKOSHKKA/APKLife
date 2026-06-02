package drakk.apklife.ru

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.chaquo.python.Python
import kotlin.concurrent.thread

class CallScheduleDialogFragment : BottomSheetDialogFragment() {

    private lateinit var recyclerView: RecyclerView
    private val callItems = mutableListOf<CallItem>()
    private lateinit var adapter: CallAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.dialog_calls_v2, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        recyclerView = view.findViewById(R.id.calls_recycler)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        adapter = CallAdapter(callItems)
        recyclerView.adapter = adapter

        loadCalls()
    }

    private fun loadCalls() {
        thread {
            try {
                val py = Python.getInstance()
                val callsModule = py.getModule("services.calls")
                val callsContext = callsModule.callAttr("get_calls_context").asMap()
                val itemsArray = callsContext[com.chaquo.python.PyObject.fromJava("items")]?.asList() ?: emptyList()
                
                val items = mutableListOf<CallItem>()
                for (i in 0 until itemsArray.size) {
                    val obj = itemsArray[i].asMap()
                    items.add(CallItem(
                        label = obj[com.chaquo.python.PyObject.fromJava("label")]?.toString() ?: "",
                        start = obj[com.chaquo.python.PyObject.fromJava("start")]?.toString() ?: "",
                        end = obj[com.chaquo.python.PyObject.fromJava("end")]?.toString() ?: "",
                        isActive = obj[com.chaquo.python.PyObject.fromJava("is_active")]?.toBoolean() ?: false,
                        type = obj[com.chaquo.python.PyObject.fromJava("type")]?.toString() ?: ""
                    ))
                }

                activity?.runOnUiThread {
                    callItems.clear()
                    callItems.addAll(items)
                    adapter.notifyDataSetChanged()
                }
            } catch (e: Exception) {
                Log.e("CallsV2", "Failed to load calls", e)
            }
        }
    }

    data class CallItem(
        val label: String,
        val start: String,
        val end: String,
        val isActive: Boolean,
        val type: String
    )

    class CallAdapter(private val items: List<CallItem>) : RecyclerView.Adapter<CallAdapter.ViewHolder>() {
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val label: TextView = view.findViewById(R.id.text_call_label)
            val time: TextView = view.findViewById(R.id.text_call_time)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_call_v2, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.label.text = if (item.type == "lesson") "${item.label} Пара" else item.label
            holder.time.text = "${item.start} - ${item.end}"
            
            if (item.isActive) {
                holder.time.setTextColor(holder.itemView.context.getColor(R.color.md3_primary))
                holder.label.setTextColor(holder.itemView.context.getColor(R.color.md3_primary))
                holder.label.setTypeface(null, android.graphics.Typeface.BOLD)
            } else {
                holder.time.setTextColor(holder.itemView.context.getColor(R.color.md3_on_surface))
                holder.label.setTextColor(holder.itemView.context.getColor(R.color.md3_on_surface_variant))
                holder.label.setTypeface(null, android.graphics.Typeface.NORMAL)
            }
        }

        override fun getItemCount() = items.size
    }
}
