package tv.dalga.launcher

import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Uygulamanın arka plan iş parçacıkları. Zayıf işlemcide daha fazlası arayüzden zaman çalar. */
object Work {
    val main = Handler(Looper.getMainLooper())

    /** Paket tarama, ayar sorguları. */
    val io: ThreadPoolExecutor = single("dalga-io", LinkedBlockingDeque())

    /** Afiş indirme. Yavaş ağ paket taramasını bekletmesin diye ayrı; iş bitince iş parçacığı kapanır. */
    val net: ThreadPoolExecutor = single("dalga-net", LinkedBlockingDeque())

    /** Kart ve arka plan çizimi. En son istenen ilk işlenir: ekranda şu an görünen odur. */
    val art: ThreadPoolExecutor = single("dalga-art", object : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable) = offerFirst(e)
    })

    private fun single(name: String, queue: LinkedBlockingDeque<Runnable>) =
        ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, queue) { r ->
            Thread({
                // THREAD_PRIORITY_BACKGROUND kısıtlı cgroup'a düşürür ve kartlar geç gelir; bir tık üstü yeterli.
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND - 3)
                r.run()
            }, name)
        }.apply { allowCoreThreadTimeOut(true) }
}
