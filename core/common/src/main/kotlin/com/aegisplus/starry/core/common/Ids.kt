package com.aegisplus.starry.core.common

import java.util.UUID

/** Random UUID string used as primary key for characters, chats, personas, etc. */
fun newId(): String = UUID.randomUUID().toString()
