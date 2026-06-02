package drakk.apklife.ru

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.search.SearchBar
import com.google.android.material.search.SearchView
import org.json.JSONArray
import java.net.URL
import kotlin.concurrent.thread

class SearchV2Fragment : Fragment() {

    private lateinit var searchBar: SearchBar
    private lateinit var searchView: SearchView
    private lateinit var resultsRecycler: RecyclerView
    private lateinit var adapter: SuggestionAdapter
    
    private var allSuggestions = listOf<Suggestion>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_search_v2, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        searchBar = view.findViewById(R.id.search_bar)
        searchView = view.findViewById(R.id.search_view)
        resultsRecycler = view.findViewById(R.id.search_results_recycler)

        searchView.setupWithSearchBar(searchBar)

        searchBar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_dev_options -> {
                    (activity as? MainActivity)?.showAdminMenu()
                    true
                }
                else -> false
            }
        }

        resultsRecycler.layoutManager = LinearLayoutManager(requireContext())
        adapter = SuggestionAdapter(emptyList()) { suggestion ->
            // Handle suggestion click
            searchBar.setText(suggestion.name)
            searchView.hide()
            
            val fragment = ScheduleV2Fragment.newInstance(suggestion.name)
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit()
        }
        resultsRecycler.adapter = adapter

        searchView.editText.setOnEditorActionListener { _, _, _ ->
            val query = searchView.text.toString()
            if (query.isNotEmpty()) {
                searchBar.setText(query)
                searchView.hide()
                val fragment = ScheduleV2Fragment.newInstance(query)
                parentFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit()
            }
            false
        }

        searchView.editText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterSuggestions(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        loadSuggestions()
        
        view.findViewById<com.google.android.material.chip.ChipGroup>(R.id.popular_chips).let { group ->
            for (i in 0 until group.childCount) {
                val chip = group.getChildAt(i) as com.google.android.material.chip.Chip
                chip.setOnClickListener {
                    val fragment = ScheduleV2Fragment.newInstance(chip.text.toString())
                    parentFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, fragment)
                        .addToBackStack(null)
                        .commit()
                }
            }
        }
    }

    private fun loadSuggestions() {
        thread {
            try {
                val py = com.chaquo.python.Python.getInstance()
                val os = py.getModule("os")
                val runtimeRoot = os.callAttr("getcwd").toString()
                val jsonPath = java.io.File(runtimeRoot, "static/suggestions.json")
                val response = jsonPath.readText()

                val jsonArray = JSONArray(response)
                val list = mutableListOf<Suggestion>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(Suggestion(obj.getString("name"), obj.getString("type")))
                }
                allSuggestions = list
                activity?.runOnUiThread {
                    Log.d("SearchV2", "Loaded ${allSuggestions.size} suggestions")
                    // Pre-fill adapter with empty list or some defaults if needed
                    filterSuggestions(searchView.text.toString())
                }
            } catch (e: Exception) {
                Log.e("SearchV2", "Failed to load suggestions", e)
            }
        }
    }

    private fun filterSuggestions(query: String) {
        if (query.isEmpty()) {
            adapter.updateData(emptyList())
            return
        }
        val filtered = allSuggestions.filter { 
            it.name.contains(query, ignoreCase = true) 
        }.take(20)
        adapter.updateData(filtered)
    }
}
