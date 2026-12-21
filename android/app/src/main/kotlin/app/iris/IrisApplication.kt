package app.iris

import android.app.Application
import android.content.Context
import app.iris.enginebridge.DeviceMonitor
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.PrivateStore
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@HiltAndroidApp
class IrisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DeviceMonitor(dependencies().engine()).attach(this)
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

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EngineAccess {
    fun engine(): IrisEngine
    fun store(): PrivateStore
}

fun Context.dependencies(): EngineAccess =
    EntryPointAccessors.fromApplication(applicationContext, EngineAccess::class.java)
