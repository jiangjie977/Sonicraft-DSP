package roro.stellar.userservice

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import com.stellar.server.IStellarService
import com.stellar.server.IUserServiceCallback
import roro.stellar.Stellar
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "StellarUserService"

object StellarUserService {

    interface ServiceCallback {
        fun onServiceConnected(service: IBinder)
        fun onServiceDisconnected()
        fun onServiceStartFailed(errorCode: Int, message: String) {}
    }

    private val activeConnections = ConcurrentHashMap<String, ConnectionRecord>()

    private class ConnectionRecord(
        val args: UserServiceArgs,
        val packageName: String,
        val callback: ServiceCallback,
        val handler: Handler?,
        var token: String? = null,
        var binder: IBinder? = null,
        var verificationToken: String = UUID.randomUUID().toString(),
        /**
         * 官方 Stellar 1.1 复用已有 user service 时回调的是旧 verificationToken。
         * 收到不匹配回调先暂存这里，等 startUserService 返回（token 落账）后直接采纳该 binder，
         * 不再 stopUserService/重建 probe（避免撤掉 AudioPolicy 打断其它应用的输出路由）。
         */
        var pendingMismatchBinder: IBinder? = null,
        /** 本次 startUserService 调用是否已返回（含返回 null），用于判定能否兑现暂存的复用 binder */
        var startCallDone: Boolean = false
    )

    @JvmStatic
    @JvmOverloads
    fun bindUserService(
        args: UserServiceArgs,
        callback: ServiceCallback,
        handler: Handler? = Handler(Looper.getMainLooper())
    ) {
        Log.i(TAG, "class=${args.className}, suffix=${args.processNameSuffix}")

        val service = Stellar.getService()
        if (service == null) {
            Log.e(TAG, "")
            dispatchCallback(handler) {
                callback.onServiceStartFailed(-1, "")
            }
            return
        }
        Log.d(TAG, "")

        val packageName = Stellar.getPackageName()
        if (packageName == null) {
            Log.e(TAG, "")
            dispatchCallback(handler) {
                callback.onServiceStartFailed(-1, "")
            }
            return
        }
        Log.d(TAG, "packageName=$packageName")

        val key = getConnectionKey(args)

        val existing = activeConnections[key]
        if (existing?.binder?.pingBinder() == true) {
            dispatchCallback(handler) {
                callback.onServiceConnected(existing.binder!!)
            }
            return
        }

        val record = ConnectionRecord(args, packageName, callback, handler)
        activeConnections[key] = record
        startRecord(service, record, key)
    }

    /** 单次 startUserService；回调由 [createAidlCallback] 按 record 当前令牌校验/采纳复用。 */
    private fun startRecord(service: IStellarService, record: ConnectionRecord, key: String) {
        val callbackToken = record.verificationToken
        synchronized(record) {
            record.pendingMismatchBinder = null
            record.startCallDone = false
        }
        val aidlCallback = createAidlCallback(record, key)
        try {
            Log.d(TAG, "")
            val bundle = record.args.toBundle(record.packageName)
            bundle.putString(UserServiceArgs.ARG_VERIFICATION_TOKEN, record.verificationToken)
            val token = service.startUserService(bundle, aidlCallback)
            Log.i(TAG, "token=$token")
            synchronized(record) {
                record.token = token
                record.startCallDone = true
            }
            // 回调是 oneway：可能早于 startUserService 返回（token 尚未落账）到达。
            // 落账后补一次判定，兑现之前暂存的复用 binder（如有）。
            resolvePendingMismatch(record, key, callbackToken)
        } catch (e: SecurityException) {
            // 修「重装后无限崩溃」：Binder 权限拒绝抛的是 SecurityException
            // （RuntimeException），不是 RemoteException，原来直接逃逸到主线程 →
            // autoStartCaptureIfNeeded 崩溃 → Activity 重启 → 再探测 → 崩溃循环（每 2~3s 一个
            // crash_java 文件）。典型场景：Stellar 服务在跑但本应用未获授权。
            // 用独立错误码 -3，便于上层给出「去 Stellar 授权」的提示而非笼统失败。
            Log.e(TAG, "startUserService 权限被拒（未获 stellar 授权）", e)
            if (activeConnections[key] === record) activeConnections.remove(key)
            dispatchCallback(record.handler) {
                record.callback.onServiceStartFailed(-3, "未获 stellar 授权，请在 Stellar 中授权本应用")
            }
        } catch (e: Exception) {
            // RemoteException 及其它运行时异常统一兜底：绝不允许从 Binder 绑定路径抛到主线程
            Log.e(TAG, "startUserService 失败", e)
            if (activeConnections[key] === record) activeConnections.remove(key)
            dispatchCallback(record.handler) {
                record.callback.onServiceStartFailed(-1, ": ${e.message}")
            }
        }
    }

    /**
     * 处理令牌不匹配（兼容官方 Stellar 1.1，不依赖改版服务端）。
     *
     * 官方 1.1 复用已存在的 user service record 时，回调携带的是旧 record 的 verificationToken，
     * 与本次客户端随机生成的 token 不一致。旧实现靠 `stopUserService(旧 token)` + 重绑重建，
     * 会撤销旧 loopback_probe 的 AudioPolicy（挂在同一 Remote Submix 上的其它应用输出音轨会被拆）。
     *
     * 现在改为：回调来自本次 startUserService（callbackToken 代数一致），且 startUserService 已返回
     * （record.token 非空，说明服务端本次确实返回了一条已有服务记录）→ 直接采纳服务端回调的
     * 已有 binder，不停服务、不重建 probe/policy。
     *
     * 回调是 oneway，可能早于 startUserService 返回（record.token 未落账）到达；此时先保留 pending，
     * 由 startRecord 落账后再次调用本函数兑现。条件不满足（binder 失效等）才上报 -2。
     */
    private fun resolvePendingMismatch(record: ConnectionRecord, key: String, callbackToken: String) {
        var adopted: IBinder? = null
        var failed = false
        synchronized(record) {
            if (record.verificationToken != callbackToken) return
            if (activeConnections[key] !== record) return
            val pending = record.pendingMismatchBinder ?: return
            // 回调早于 startUserService 返回：先保留 pending，等 startRecord 落账后再判定
            if (!record.startCallDone) return
            record.pendingMismatchBinder = null
            if (record.token != null && pending.pingBinder()) {
                record.binder = pending
                adopted = pending
            } else {
                failed = true
            }
        }
        val binderToAdopt = adopted
        if (binderToAdopt != null) {
            Log.i(TAG, "验证令牌不匹配：采纳服务端复用的已有 binder（不重建服务/AudioPolicy）")
            dispatchCallback(record.handler) {
                record.callback.onServiceConnected(binderToAdopt)
            }
        } else if (failed) {
            Log.e(TAG, "验证令牌不匹配且无法采纳复用 binder（token 未落账或 binder 失效）")
            if (activeConnections[key] === record) activeConnections.remove(key)
            dispatchCallback(record.handler) {
                record.callback.onServiceStartFailed(-2, "验证令牌不匹配")
            }
        }
    }

    @JvmStatic
    fun unbindUserService(args: UserServiceArgs) {
        val key = getConnectionKey(args)
        Log.i(TAG, "key=$key")

        val record = activeConnections[key]
        if (record == null) {
            Log.w(TAG, "key=$key")
            return
        }

        val token = record.token
        if (token == null) {
            Log.w(TAG, "")
            activeConnections.remove(key)
            dispatchCallback(record.handler) {
                record.callback.onServiceDisconnected()
            }
            return
        }

        val service = Stellar.getService()
        if (service == null) {
            Log.w(TAG, "")
            activeConnections.remove(key)
            dispatchCallback(record.handler) {
                record.callback.onServiceDisconnected()
            }
            return
        }

        activeConnections.remove(key)

        try {
            Log.i(TAG, "token=$token")
            service.stopUserService(token)
        } catch (e: RemoteException) {
            Log.e(TAG, "", e)
        }

        dispatchCallback(record.handler) {
            record.callback.onServiceDisconnected()
        }
    }

    @JvmStatic
    fun peekUserService(args: UserServiceArgs): IBinder? {
        val key = getConnectionKey(args)
        val record = activeConnections[key] ?: return null
        return if (record.binder?.pingBinder() == true) record.binder else null
    }

    @JvmStatic
    fun getUserServiceCount(): Int {
        val service = Stellar.getService() ?: return 0
        return try {
            service.userServiceCount
        } catch (e: RemoteException) {
            0
        }
    }

    private fun getConnectionKey(args: UserServiceArgs): String =
        "${args.className}:${args.processNameSuffix}"

    private fun dispatchCallback(handler: Handler?, action: () -> Unit) {
        handler?.post(action) ?: action()
    }

    private fun createAidlCallback(record: ConnectionRecord, key: String): IUserServiceCallback.Stub {
        // 本次回调绑定的令牌代数：令牌更换/断开后，旧服务/旧事务的迟到回调直接忽略，
        // 避免误采纳非本次 startUserService 的 binder，也防 unbind 时重复通知。
        val callbackToken = record.verificationToken
        return object : IUserServiceCallback.Stub() {
            override fun onServiceConnected(service: IBinder, returnedToken: String?) {
                if (record.verificationToken != callbackToken) return
                Log.i(TAG, "服务已连接, binder=$service")
                if (returnedToken != record.verificationToken) {
                    // 官方 Stellar 1.1 复用已有 daemon 时会回传旧 record 的 verificationToken。
                    // 当前回调对象是本次 startUserService 传入的（上面的 callbackToken 代数校验已挡陈旧回调）；
                    // 先暂存 binder，待 record.token 落账（startUserService 已返回）后直接采纳，不 stop/重建。
                    synchronized(record) {
                        if (record.verificationToken != callbackToken) return
                        record.pendingMismatchBinder = service
                    }
                    Log.i(TAG, "验证令牌不匹配：暂存服务端返回的已有 binder，待 startUserService 落账后采纳")
                    dispatchCallback(record.handler) { resolvePendingMismatch(record, key, callbackToken) }
                    return
                }
                record.binder = service
                dispatchCallback(record.handler) {
                    record.callback.onServiceConnected(service)
                }
            }

            override fun onServiceDisconnected() {
                if (record.verificationToken != callbackToken) return
                Log.i(TAG, "服务断开连接")
                record.binder = null
                record.verificationToken = UUID.randomUUID().toString()
                Log.d(TAG, "已更换验证令牌")
                activeConnections.remove(key)
                dispatchCallback(record.handler) {
                    record.callback.onServiceDisconnected()
                }
            }

            override fun onServiceStartFailed(errorCode: Int, message: String) {
                if (record.verificationToken != callbackToken) return
                Log.e(TAG, "服务启动失败, code=$errorCode, msg=$message")
                activeConnections.remove(key)
                dispatchCallback(record.handler) {
                    record.callback.onServiceStartFailed(errorCode, message)
                }
            }
        }
    }
}
