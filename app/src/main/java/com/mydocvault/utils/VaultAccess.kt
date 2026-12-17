package com.mydocvault.utils

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex

/** File moves, database edits and backup snapshots must see the same vault contents. */
@Singleton
class VaultAccess @Inject constructor() {
    val lock = Mutex()
}
