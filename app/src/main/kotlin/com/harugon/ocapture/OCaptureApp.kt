package com.harugon.ocapture

import android.app.Application
import com.harugon.ocapture.core.camera.CameraEngine
import com.harugon.ocapture.core.camera.CapabilityProbe
import com.harugon.ocapture.core.camera.StreamMeasurement
import com.harugon.ocapture.core.database.OCaptureDatabase
import com.harugon.ocapture.core.database.OCaptureRepository
import com.harugon.ocapture.core.sensor.MotionSensor
import com.harugon.ocapture.core.storage.AppPreferences
import com.harugon.ocapture.core.storage.CaptureStorage
import com.harugon.ocapture.core.storage.ExportManager
import com.harugon.ocapture.core.storage.ReferenceStore
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.data.CapabilityRepository
import com.harugon.ocapture.data.CaptureService
import com.harugon.ocapture.data.ReferenceService
import com.harugon.ocapture.data.ThermalMonitor
import com.harugon.updater.UpdateManager
import com.harugon.updater.Updater
import com.harugon.updater.UpdaterConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 依存関係の手動DI（外部ライブラリを増やさない）。 */
class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = OCaptureDatabase.create(app)
    val repository = OCaptureRepository(database)
    val preferences = AppPreferences(app)
    val storage = CaptureStorage(app)
    val referenceStore = ReferenceStore(app)
    val exportManager = ExportManager(app, storage)
    val probe = CapabilityProbe(app)
    val measurement = StreamMeasurement(app)
    val capabilities = CapabilityRepository(probe, repository, preferences, BuildConfig.VERSION_NAME)
    val engine = CameraEngine(app)
    val motion = MotionSensor(app)
    val thermal = ThermalMonitor(app)
    val captureService = CaptureService(storage, repository, probe, BuildConfig.VERSION_NAME)
    val referenceService = ReferenceService(app, storage, referenceStore, repository)

    /** 自動アップデート。配信コントローラーの URL を渡してビルドしたときだけ作る（空なら null で、通信もしない）。 */
    val updater: UpdateManager? = BuildConfig.UPDATE_BASE_URL.takeIf { it.isNotBlank() }?.let { url ->
        Updater.initialize(
            app,
            UpdaterConfig(
                baseUrl = url,
                appId = BuildConfig.UPDATE_APP_ID,
                isDebugBuild = BuildConfig.DEBUG,
                notificationIcon = R.drawable.ic_stat_update,
            ),
        )
    }
}

class OCaptureApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Release ビルドなら定期確認の登録と起動時確認を行う。Debug ビルドでは何もしない（定期ジョブも止める）
        container.updater?.onAppStart()
        container.appScope.launch {
            OpenCv.ensureInitialized()
            container.repository.seedBuiltInPresets(System.currentTimeMillis())
            // 強制終了後の不完全ファイルを整理する（15.2節）
            container.storage.cleanupPending()
        }
    }
}
