package drakk.apklife.ru

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class SuggestionAdapter(
    private var suggestions: List<Suggestion>,
    private val onClick: (Suggestion) -> Unit
) : RecyclerView.Adapter<SuggestionAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.suggestion_icon)
        val name: TextView = view.findViewById(R.id.suggestion_name)
        val type: TextView = view.findViewById(R.id.suggestion_type)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_suggestion, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val suggestion = suggestions[position]
        holder.name.text = suggestion.name
        
        holder.type.text = when (suggestion.type) {
            "Student" -> "Группа"
            "Teacher" -> "Преподаватель"
            "Classroom" -> "Кабинет"
            else -> suggestion.type
        }

        val iconRes = when (suggestion.type) {
            "Teacher" -> R.drawable.ic_teacher
            "Classroom" -> R.drawable.ic_classroom
            "Student" -> R.drawable.ic_group
            else -> R.drawable.ic_search
        }
        holder.icon.setImageResource(iconRes)

        holder.itemView.setOnClickListener { onClick(suggestion) }
    }

    override fun getItemCount() = suggestions.size

    fun updateData(newSuggestions: List<Suggestion>) {
        suggestions = newSuggestions
        notifyDataSetChanged()
    }
}
