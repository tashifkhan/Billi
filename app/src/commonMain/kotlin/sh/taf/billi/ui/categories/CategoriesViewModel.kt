package sh.taf.billi.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.data.Category
import sh.taf.billi.data.repository.CategoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The Categories screen and the pickers that add one. */
class CategoriesViewModel(
    private val categoriesRepository: CategoryRepository,
    private val snackbarManager: SnackbarManager
) : ViewModel() {

    val categories: StateFlow<List<Category>> = categoriesRepository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** [onAdded] gets the new category's id, so a picker can select it. */
    fun addCategory(name: String, type: String, color: String, icon: String, onAdded: (Int) -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = categoriesRepository.insertCategory(
                Category(
                    name = trimmed,
                    type = type,
                    icon = icon,
                    color = color,
                    orderIndex = categories.value.size
                )
            )
            snackbarManager.show("Category added")
            onAdded(id.toInt())
        }
    }

    fun updateCategory(category: Category) {
        viewModelScope.launch {
            categoriesRepository.updateCategory(category)
        }
    }

    fun deleteCategory(category: Category) {
        viewModelScope.launch {
            val deleted = categoriesRepository.deleteCategory(category)
            if (deleted) {
                snackbarManager.show("Category deleted")
            } else {
                snackbarManager.show("${category.name} has transactions — reassign them first")
            }
        }
    }
}
