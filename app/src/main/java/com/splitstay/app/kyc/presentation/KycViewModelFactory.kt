package com.splitstay.app.kyc.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.splitstay.app.kyc.data.KycRepository
import com.splitstay.app.kyc.data.LocalKycRepository

class KycViewModelFactory(
    private val localRepository: LocalKycRepository,
    private val cloudRepository: KycRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(KycViewModel::class.java)) {
            return KycViewModel(localRepository, cloudRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
