package com.example.roadintelligence

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.roadintelligence.data.local.RoadDatabase
import com.example.roadintelligence.data.remote.ApiClientFactory
import com.example.roadintelligence.data.sync.RoadEventSyncManager
import com.example.roadintelligence.model.AppSettings
import com.example.roadintelligence.ui.main.MainScreen
import com.example.roadintelligence.ui.main.MainScreenViewModel

@Composable
fun MainNavigation() {
  val backStack = rememberNavBackStack(Main)
  val context = LocalContext.current.applicationContext

  val mainViewModel: MainScreenViewModel = viewModel(
    factory = object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val db = RoadDatabase(context)
        val defaultSettings = AppSettings()
        var vmRef: MainScreenViewModel? = null
        val syncManager = RoadEventSyncManager(
          database = db,
          apiProvider = { ApiClientFactory.create(vmRef?.uiState?.value?.settings?.apiBaseUrl ?: defaultSettings.apiBaseUrl) }
        )
        val vm = MainScreenViewModel(database = db, syncManager = syncManager)
        vmRef = vm
        return vm as T
      }
    }
  )

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryProvider =
      entryProvider {
        entry<Main> {
          MainScreen(viewModel = mainViewModel)
        }
      },
  )
}
