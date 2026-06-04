package com.example.data

import android.content.Context
import com.example.utils.ReminderScheduler
import kotlinx.coroutines.flow.Flow

class ReminderRepository(
    private val context: Context,
    private val reminderDao: ReminderDao,
    private val userProfileDao: UserProfileDao
) {
    // ---- Keep track of dynamic login/profile streams ----
    val loggedInUserFlow: Flow<UserProfile?> = userProfileDao.getLoggedInUserProfileFlow()

    suspend fun getLoggedInUser(): UserProfile? = userProfileDao.getLoggedInUserProfile()

    suspend fun findUserByUsername(username: String): UserProfile? =
        userProfileDao.getUserProfileByUsername(username)

    suspend fun registerUser(profile: UserProfile) =
        userProfileDao.insertUserProfile(profile)

    suspend fun loginUser(profile: UserProfile) {
        userProfileDao.logoutAllUsers()
        userProfileDao.updateUserProfile(profile.copy(isLoggedIn = true))
    }

    suspend fun logoutAll() = userProfileDao.logoutAllUsers()

    // ---- Reminder related functions synced with alarm systems ----
    val allReminders: Flow<List<Reminder>> = reminderDao.getAllRemindersFlow()

    suspend fun getReminderById(id: Int): Reminder? = reminderDao.getReminderById(id)

    suspend fun addReminder(reminder: Reminder): Int {
        val insertedId = reminderDao.insertReminder(reminder).toInt()
        val storedReminder = reminder.copy(id = insertedId)
        if (storedReminder.isActive) {
            ReminderScheduler.scheduleReminder(context, storedReminder)
        }
        return insertedId
    }

    suspend fun updateReminder(reminder: Reminder) {
        reminderDao.updateReminder(reminder)
        if (reminder.isActive) {
            // Re-schedule current timing
            ReminderScheduler.scheduleReminder(context, reminder)
        } else {
            // Cancel current alarm if toggled inactive
            ReminderScheduler.cancelReminder(context, reminder.id)
        }
    }

    suspend fun deleteReminder(reminder: Reminder) {
        reminderDao.deleteReminder(reminder)
        ReminderScheduler.cancelReminder(context, reminder.id)
    }

    suspend fun deleteReminderById(id: Int) {
        reminderDao.deleteReminderById(id)
        ReminderScheduler.cancelReminder(context, id)
    }
}
