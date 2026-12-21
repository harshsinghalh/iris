package app.iris

import android.app.Application
import android.content.Context
import app.iris.enginebridge.DeviceMonitor
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.PrivateStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

@HiltAndroidApp
class IrisApplication : Application() {
    @Inject lateinit var engine: IrisEngine

    override fun onCreate() {
        super.onCreate()
        DeviceMonitor(engine).attach(this)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object EngineModule {
    @Provides
    @Singleton
    fun engine(@ApplicationContext context: Context) = IrisEngine(context)

    @Provides
    @Singleton
    fun store(@ApplicationContext context: Context) = PrivateStore(context)
}
