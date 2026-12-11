package com.rmcs.service;

import com.rmcs.device.Measurement;
import com.rmcs.device.ResistanceMeter;
import com.rmcs.device.SerialConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 电阻计后台服务。
 * 负责建立连接、连接后立即查询一次，随后按配置间隔定时轮询。
 * 所有串口 I/O 都在名为 rmcs-meter 的后台单线程中执行，保证同一时刻只有一个串口事务。
 */
public class MeterService {

    /** 连续读取失败多少次判定为断线 */
    private static final int MAX_FAIL_BEFORE_OFFLINE = 3;

    /** 串口连接成功后到设置量程之间的等待（毫秒） */
    private static final long RANGE_SET_DELAY_MS = 30_000L;

    /** 设置量程完成后到首次测量之间的间隔（毫秒），避免测量命令打断量程设置。 */
    private static final long MEASURE_START_DELAY_MS = 500L;

    private final ResistanceMeter meter;
    private final SerialConfig config;
    private final MeasurementListener listener;
    private final ScheduledExecutorService scheduler;

    private volatile boolean connected;
    private volatile boolean polling;
    private volatile ScheduledFuture<?> pollTask;
    private int failCount;

    public MeterService(ResistanceMeter meter, SerialConfig config, MeasurementListener listener) {
        this.meter = meter;
        this.config = config;
        this.listener = listener;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "rmcs-meter");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** 建立连接；成功后立即查询一次，再转入定时轮询。 */
    public void connect() {
        try {
            scheduler.execute(this::connectInternal);
        } catch (RejectedExecutionException e) {
            // 服务已 shutdown（例如重连串口后旧服务关闭），不应抛出到调用方
            listener.onConnectionFailed("采集服务已关闭，无法建立连接");
        }
    }

    private void connectInternal() {
        try {
            // 断线后串口对象可能仍持有旧句柄，先释放再重新打开，避免必须重启软件。
            cancelPolling();
            if (meter.isOpen()) {
                meter.close();
            }
            meter.open();
            connected = true;
            failCount = 0;
            listener.onConnected();
            listener.onLog("COM4 已连接，等待 30 秒后设置量程 ...");
            sleep(RANGE_SET_DELAY_MS, "连接后等待设置量程");
            listener.onLog("COM4 返回 · 设置量程: " + describeResponse(meter.setRange()));
            sleep(MEASURE_START_DELAY_MS, "设置量程后等待首次测量");
            pollOnce();       // 量程设置完成后查询一次
            startPolling();   // 之后按间隔定时轮询
        } catch (Exception e) {
            connected = false;
            listener.onConnectionFailed(describe(e));
        }
    }

    /** 开始 / 恢复定时轮询（未连接时不生效，已在轮询时不重复启动）。 */
    public void startPolling() {
        if (!connected || polling) {
            return;
        }
        polling = true;
        long interval = config.getPollIntervalMs();
        pollTask = scheduler.scheduleWithFixedDelay(this::pollOnce, interval, interval, TimeUnit.MILLISECONDS);
        listener.onLog("电阻计定时轮询已启动，间隔 " + (interval / 1000) + " 秒");
    }

    /** 暂停定时轮询（串口保持打开）。 */
    public void stopPolling() {
        if (!polling) {
            return;
        }
        cancelPolling();
        listener.onLog("电阻计定时轮询已暂停");
    }

    private void cancelPolling() {
        polling = false;
        ScheduledFuture<?> task = this.pollTask;
        this.pollTask = null;
        if (task != null) {
            task.cancel(false);
        }
    }

    /** 关闭串口并释放后台线程，退出系统前调用。 */
    public void shutdown() {
        polling = false;
        ScheduledFuture<?> task = this.pollTask;
        this.pollTask = null;
        if (task != null) {
            task.cancel(false);
        }
        try {
            scheduler.submit(meter::close);
        } catch (RejectedExecutionException ignored) {
            meter.close();
        }
        scheduler.shutdown();
        try {
            scheduler.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        connected = false;
    }

    public boolean isConnected() {
        return connected;
    }

    public SerialConfig getConfig() {
        return config;
    }

    /** 执行一次测量，并把结果或异常回传给监听方。 */
    private void pollOnce() {
        if (!connected) {
            return;
        }
        try {
            Measurement measurement = meter.measure();
            failCount = 0;
            listener.onMeasurement(measurement);
        } catch (Exception e) {
            failCount++;
            String reason = describe(e);
            listener.onReadError(reason);
            if (failCount >= MAX_FAIL_BEFORE_OFFLINE) {
                connected = false;
                stopPolling();
                listener.onDisconnected("连续 " + failCount + " 次读取失败：" + reason);
            }
        }
    }

    private static void sleep(long ms, String what) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(what + "时被中断", e);
        }
    }

    private String describe(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    /** 把仪器实际应答格式化为 ASCII + HEX，便于与网页调试助手逐字节核对。 */
    private String describeResponse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "(无返回)";
        String ascii = new String(bytes, StandardCharsets.US_ASCII).trim();
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02X ", b));
        return "ASCII=" + (ascii.isEmpty() ? "(空)" : ascii) + " | HEX=" + hex.toString().trim();
    }
}
