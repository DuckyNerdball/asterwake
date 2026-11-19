package dev.nxnative.android;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.*;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One import's GPU compiler, isolated from Python and gameplay. Unbinding ends its native state. */
public final class GpuPrepareService extends Service {
    private boolean started;
    private SaveStore.Lock cacheLock;
    private final Messenger endpoint = new Messenger(new Handler(Looper.getMainLooper(), message -> {
        if (message.what == STOP) {
            android.os.Process.killProcess(android.os.Process.myPid());
            return true;
        }
        if (started || message.replyTo == null) return true;
        started = true;
        Bundle request = message.getData();
        Messenger reply = message.replyTo;
        new Thread(() -> {
            String result, outcome = "failed";
            try {
                String title = request.getString("title");
                Pack pack = Pack.read(new File(request.getString("pack")));
                if (!title.equals(pack.titleId)) throw new IOException("the pack title differs from the import job");
                Native.load(title);
                String key = Native.configure(pack);
                File temp = GpuCacheLease.cacheDirectory(getExternalFilesDir(null), title, key);
                if (!temp.isDirectory() && !temp.mkdirs()) throw new IOException("cannot create GPU cache folder");
                cacheLock = GpuCacheLease.tryCompiler(GpuCacheLease.scope(getNoBackupFilesDir(), title, key));
                if (cacheLock == null) {
                    outcome = "busy";
                    throw new IOException("this build's GPU cache is in use");
                }
                File library = ShaderLibs.hostLibrary(pack.dir, title, BuildConfig.NX_DMSH_VK_CHAIN,
                        BuildConfig.NX_DMSH_VK_ABI, BuildConfig.NX_DMSH_VK_ABI_COMPAT);
                if (library == null) throw new IOException("no validated shader library");
                File log = new File(request.getString("log"));
                if (Native.openLog(log.getPath()) != 0) throw new IOException("cannot open GPU preparation log");
                List<String> env = new ArrayList<>();
                ThorProfile.ensureDriver(this, title);
                GpuDriver.env(this, title, env);
                env.add("DM_TEMP=" + temp);
                env.add("DM_VK_IMPORT_PROGRESS=" + ComputeProgress.file(this, temp, title));
                env.add("DM_VK_SHLIB=" + library);
                env.add("DM_VK_PREWARM=0");
                env.add("DM_VK_PSO_ASYNC=0");
                env.add("DM_VK_CS_ASYNC=0");
                env.add("DM_VK_LAYER=0");
                if (Prefs.fp16(this, title)) { env.add("TU_DEBUG=fp16"); env.add("FD_MESA_DEBUG=fp16"); }
                Native.selftestEnv(env.toArray(new String[0]));
                int rc = Native.prepareCompute();
                outcome = rc == 0 ? "complete" : "failed";
                result = "GPU import preparation returned " + rc + "; graphics pipelines require recorded draw state; log: " + log;
            } catch (Exception | LinkageError e) {
                result = "GPU import preparation unavailable: " + e.getMessage();
            }
            try {
                Message done = Message.obtain(null, 1);
                Bundle data = new Bundle(); data.putString("result", result); data.putString("outcome", outcome); done.setData(data);
                reply.send(done);
            } catch (RemoteException ignored) { /* the importing process ended */ }
        }, "nx-gpu-import").start();
        return true;
    }));

    @Override public IBinder onBind(Intent intent) { return endpoint.getBinder(); }
    @Override public boolean onUnbind(Intent intent) {
        // Keep the cache lease until every native worker has stopped with this process.
        android.os.Process.killProcess(android.os.Process.myPid());
        return false;
    }

    /** Called on PackService's worker. Cancellation unbinds and terminates only the compiler process. */
    static final int STOP = 2;

    static final class Result {
        final String message;
        final boolean cancelled, complete;
        Result(String message, String outcome) {
            this.message = message;
            cancelled = "cancelled".equals(outcome) || "busy".equals(outcome);
            complete = "complete".equals(outcome);
        }
    }

    static Result run(Context context, Job job, BooleanSupplier cancelled) throws InterruptedException {
        if (cancelled.getAsBoolean()) return new Result("GPU preparation cancelled", "cancelled");
        java.util.concurrent.atomic.AtomicBoolean closing = new java.util.concurrent.atomic.AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);
        CountDownLatch exited = new CountDownLatch(1);
        // Accessed only on the main looper, including the unbind below.
        IBinder[] remote = {null};
        Result[] result = {new Result("GPU preparation service disconnected", "failed")};
        Messenger reply = new Messenger(new Handler(Looper.getMainLooper(), message -> {
            Bundle data = message.getData();
            result[0] = new Result(data.getString("result"), data.getString("outcome"));
            done.countDown(); return true;
        }));
        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (closing.get() || remote[0] != null || done.getCount() == 0) return;
                remote[0] = binder;
                try { binder.linkToDeath(() -> { exited.countDown(); done.countDown(); }, 0); }
                catch (RemoteException e) { exited.countDown(); done.countDown(); return; }
                Message request = Message.obtain(null, 1); request.replyTo = reply;
                Bundle data = new Bundle(); data.putString("title", job.titleId());
                data.putString("pack", job.pack().getPath());
                data.putString("log", new File(new File(job.dir(), "logs"), "gpu.log").getPath());
                request.setData(data);
                try { new Messenger(binder).send(request); }
                catch (RemoteException e) { result[0] = new Result("GPU preparation service: " + e, "failed"); done.countDown(); }
            }
            @Override public void onServiceDisconnected(ComponentName name) { done.countDown(); }
            @Override public void onBindingDied(ComponentName name) { done.countDown(); }
            @Override public void onNullBinding(ComponentName name) { done.countDown(); }
        };
        boolean bound = context.bindService(new Intent(context, GpuPrepareService.class), connection, Context.BIND_AUTO_CREATE);
        try {
            if (!bound) return new Result("GPU preparation service could not bind", "failed");
            while (!done.await(100, TimeUnit.MILLISECONDS))
                if (cancelled.getAsBoolean()) return new Result("GPU preparation cancelled", "cancelled");
            return result[0];
        } finally {
            // Unbinding schedules onUnbind; it does not wait for the remote process or its
            // cache lease to end. Keep completion/another bind behind the death notification.
            closing.set(true);
            new Handler(Looper.getMainLooper()).post(() -> {
                IBinder compiler = remote[0];
                if (compiler != null) {
                    try { new Messenger(compiler).send(Message.obtain(null, STOP)); }
                    catch (RemoteException ignored) { /* death notification releases the waiter */ }
                }
                try { context.unbindService(connection); }
                catch (IllegalArgumentException e) { if (bound) throw e; }
                finally { if (compiler == null) exited.countDown(); }
            });
            boolean interrupted = false;
            for (;;) {
                try { exited.await(); break; }
                catch (InterruptedException e) { interrupted = true; }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
