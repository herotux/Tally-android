package app.chobkhat.goals.data

import kotlinx.coroutines.flow.Flow
import java.util.UUID

class PlannerRepository(private val dao: GoalsDao) {
    fun observeTasks(): Flow<List<PlannerTaskEntity>> = dao.observeTasks()
    fun observeNotes(): Flow<List<PlannerNoteEntity>> = dao.observeNotes()
    fun observeShoppingLists(): Flow<List<ShoppingListEntity>> = dao.observeShoppingLists()
    fun observeShoppingItems(listId: String): Flow<List<ShoppingItemEntity>> = dao.observeShoppingItems(listId)

    suspend fun addTask(title: String, description: String = "", goalId: String? = null, dueAtEpochDay: Long? = null, priority: Int = 1, reminderEnabled: Boolean = false): PlannerTaskEntity {
        require(title.isNotBlank())
        val now = System.currentTimeMillis()
        val task = PlannerTaskEntity(UUID.randomUUID().toString(), title.trim(), description.trim(), goalId, dueAtEpochDay, priority.coerceIn(0, 2), false, reminderEnabled, now, now)
        dao.upsertTask(task)
        return task
    }

    suspend fun setTaskCompleted(task: PlannerTaskEntity, completed: Boolean) {
        dao.upsertTask(task.copy(completed = completed, updatedAt = System.currentTimeMillis()))
    }

    suspend fun updateTask(task: PlannerTaskEntity, title: String, description: String, goalId: String?, dueAtEpochDay: Long?, priority: Int, reminderEnabled: Boolean) {
        require(title.isNotBlank())
        dao.upsertTask(task.copy(title = title.trim(), description = description.trim(), goalId = goalId, dueAtEpochDay = dueAtEpochDay, priority = priority.coerceIn(0, 2), reminderEnabled = reminderEnabled, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteTask(id: String) = dao.deleteTask(id)

    suspend fun saveNote(id: String?, title: String, body: String, goalId: String? = null) {
        require(title.isNotBlank() || body.isNotBlank())
        val now = System.currentTimeMillis()
        dao.upsertNote(PlannerNoteEntity(id ?: UUID.randomUUID().toString(), title.trim(), body.trim(), goalId, now, now))
    }

    suspend fun deleteNote(id: String) = dao.deleteNote(id)

    suspend fun createShoppingList(title: String, goalId: String? = null): String {
        require(title.isNotBlank())
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.upsertShoppingList(ShoppingListEntity(id, title.trim(), goalId, now, now))
        return id
    }

    suspend fun addShoppingItem(listId: String, title: String, quantity: Double = 1.0, unit: String = "عدد", estimatedUnitPrice: Long? = null) {
        require(title.isNotBlank())
        require(quantity.isFinite() && quantity > 0.0)
        val list = dao.getShoppingList(listId) ?: error("Shopping list not found")
        dao.upsertShoppingItem(ShoppingItemEntity(id = UUID.randomUUID().toString(), listId = listId, title = title.trim(), quantity = quantity, unit = unit, estimatedUnitPrice = estimatedUnitPrice, actualUnitPrice = null, checked = false, purchased = false, purchaseTransactionId = "", createdAt = System.currentTimeMillis()))
        dao.upsertShoppingList(list.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun setShoppingItemChecked(item: ShoppingItemEntity, checked: Boolean) {
        dao.upsertShoppingItem(item.copy(checked = checked))
    }

    suspend fun setActualPrice(itemId: String, price: Long?) {
        require(price == null || price >= 0L)
        dao.updateActualPrice(itemId, price)
    }

    suspend fun deleteShoppingItem(id: String) = dao.deleteShoppingItem(id)
    suspend fun deleteShoppingList(id: String) = dao.deleteShoppingList(id)
}
