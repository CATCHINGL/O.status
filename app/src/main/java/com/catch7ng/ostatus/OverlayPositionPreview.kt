package com.catch7ng.ostatus

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

/** Pause the overlay's pixel shift only while editing the overlay itself. */
internal object OverlayPositionPreview : DefaultLifecycleObserver {
    private val visiblePages = mutableSetOf<LifecycleOwner>()
    private val previewing = MutableLiveData(false)
    val active: LiveData<Boolean> get() = previewing

    override fun onStart(owner: LifecycleOwner) {
        visiblePages.add(owner)
        if (previewing.value != true) previewing.value = true
    }

    override fun onStop(owner: LifecycleOwner) {
        visiblePages.remove(owner)
        if (visiblePages.isEmpty() && previewing.value == true) previewing.value = false
    }
}
