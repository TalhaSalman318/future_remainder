package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profiles")
data class UserProfile(
    @PrimaryKey val username: String,
    val email: String,
    val passwordHash: String, // simple hashing/storing
    val fullName: String,
    val isLoggedIn: Boolean = false
)
