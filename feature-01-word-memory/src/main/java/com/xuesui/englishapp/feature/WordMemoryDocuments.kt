package com.xuesui.englishapp.feature

import android.content.Context
import com.xuesui.englishapp.bridge.RoomStudyDocumentGateway
import com.xuesui.englishapp.contracts.StudyDocumentGateway
import com.xuesui.englishapp.data.WordMemoryDatabase

fun wordMemoryDocuments(context: Context): StudyDocumentGateway =
    RoomStudyDocumentGateway(WordMemoryDatabase.getInstance(context.applicationContext))
