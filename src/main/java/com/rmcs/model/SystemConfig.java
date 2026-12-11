package com.rmcs.model;

/** 系统配置（UI 层）：串口/PLC IP/采样间隔/自动开关等。 */
public class SystemConfig {

    private TestStandard standard = new TestStandard();
    private String comPort = "COM4";
    private int baudRate = 9600;
    /** 电阻计测量指令（ASCII，支持 \r \n 转义） */
    private String measureCommand = ":FETCh?\r\n";
    private String plcIp = "192.168.0.8";
    private int plcPort = 102;
    private int plcRack = 0;
    // S7-1200 常用 Rack=0 / Slot=1（部分固件用 0），可在参数设定中修改
    private int plcSlot = 1;
    private int plcProductLen = 256;
    private int plcPollMs = 200;
    private boolean plcMock = false;
    // PLC 型号（当前固定 S7-1200，保留字段便于后续扩展）
    private String plcModel = "S7-1200";
    // PLC → 上位机 数据区
    private int plcDataDb = 36;
    private int plcHeartbeatOffset = 0;
    private int plcNameOffset = 2;
    private int plcUpdateFlagOffset = 258;
    private int plcSideOffset = 260;
    private int plcRowOffset = 262;
    private int plcColOffset = 264;
    private int plcYCodeOffset = 266;
    // 上位机 → PLC 控制区
    private int plcControlDb = 37;
    private int plcAckOffset = 0;
    private int plcMasterStartOffset = 6; // 设备启动（总启动）DB37.6.0
    private int plcStartOffset = 8;      // Y1 启动 DB37.8.0
    private int plcStartY2Offset = 10;   // Y2 启动 DB37.10.0
    private int plcStopOffset = 2;
    private int plcResetOffset = 4;
    private long pollIntervalMs = 60_000L;
    private boolean autoFetch = true;
    // 数据留存策略：日志至少保留 7 天（满足"至少一周"），履历保留 90 天，启动时会按此清理过期数据
    private int logRetentionDays = 7;
    private int historyRetentionDays = 90;

    public TestStandard getStandard() { return standard; }
    public void setStandard(TestStandard standard) { this.standard = standard; }

    public String getComPort() { return comPort; }
    public void setComPort(String comPort) { this.comPort = comPort; }

    public int getBaudRate() { return baudRate; }
    public void setBaudRate(int baudRate) { this.baudRate = baudRate; }

    public String getMeasureCommand() { return measureCommand; }
    public void setMeasureCommand(String measureCommand) { this.measureCommand = measureCommand; }

    public String getPlcIp() { return plcIp; }
    public void setPlcIp(String plcIp) { this.plcIp = plcIp; }
    public int getPlcPort() { return plcPort; }
    public void setPlcPort(int plcPort) { this.plcPort = plcPort; }

    public int getPlcRack() { return plcRack; }
    public void setPlcRack(int plcRack) { this.plcRack = plcRack; }

    public int getPlcSlot() { return plcSlot; }
    public void setPlcSlot(int plcSlot) { this.plcSlot = plcSlot; }

    public int getPlcProductLen() { return plcProductLen; }
    public void setPlcProductLen(int plcProductLen) { this.plcProductLen = plcProductLen; }

    public int getPlcPollMs() { return plcPollMs; }
    public void setPlcPollMs(int plcPollMs) { this.plcPollMs = plcPollMs; }

    public boolean isPlcMock() { return plcMock; }
    public void setPlcMock(boolean plcMock) { this.plcMock = plcMock; }

    public String getPlcModel() { return plcModel; }
    public void setPlcModel(String plcModel) { this.plcModel = plcModel; }

    public int getPlcDataDb() { return plcDataDb; }
    public void setPlcDataDb(int plcDataDb) { this.plcDataDb = plcDataDb; }
    public int getPlcHeartbeatOffset() { return plcHeartbeatOffset; }
    public void setPlcHeartbeatOffset(int plcHeartbeatOffset) { this.plcHeartbeatOffset = plcHeartbeatOffset; }
    public int getPlcNameOffset() { return plcNameOffset; }
    public void setPlcNameOffset(int plcNameOffset) { this.plcNameOffset = plcNameOffset; }
    public int getPlcUpdateFlagOffset() { return plcUpdateFlagOffset; }
    public void setPlcUpdateFlagOffset(int plcUpdateFlagOffset) { this.plcUpdateFlagOffset = plcUpdateFlagOffset; }
    public int getPlcSideOffset() { return plcSideOffset; }
    public void setPlcSideOffset(int plcSideOffset) { this.plcSideOffset = plcSideOffset; }
    public int getPlcRowOffset() { return plcRowOffset; }
    public void setPlcRowOffset(int plcRowOffset) { this.plcRowOffset = plcRowOffset; }
    public int getPlcColOffset() { return plcColOffset; }
    public void setPlcColOffset(int plcColOffset) { this.plcColOffset = plcColOffset; }
    public int getPlcYCodeOffset() { return plcYCodeOffset; }
    public void setPlcYCodeOffset(int plcYCodeOffset) { this.plcYCodeOffset = plcYCodeOffset; }

    public int getPlcControlDb() { return plcControlDb; }
    public void setPlcControlDb(int plcControlDb) { this.plcControlDb = plcControlDb; }
    public int getPlcAckOffset() { return plcAckOffset; }
    public void setPlcAckOffset(int plcAckOffset) { this.plcAckOffset = plcAckOffset; }
    public int getPlcMasterStartOffset() { return plcMasterStartOffset; }
    public void setPlcMasterStartOffset(int plcMasterStartOffset) { this.plcMasterStartOffset = plcMasterStartOffset; }
    public int getPlcStartOffset() { return plcStartOffset; }
    public void setPlcStartOffset(int plcStartOffset) { this.plcStartOffset = plcStartOffset; }
    public int getPlcStartY2Offset() { return plcStartY2Offset; }
    public void setPlcStartY2Offset(int plcStartY2Offset) { this.plcStartY2Offset = plcStartY2Offset; }
    public int getPlcStopOffset() { return plcStopOffset; }
    public void setPlcStopOffset(int plcStopOffset) { this.plcStopOffset = plcStopOffset; }
    public int getPlcResetOffset() { return plcResetOffset; }
    public void setPlcResetOffset(int plcResetOffset) { this.plcResetOffset = plcResetOffset; }

    public long getPollIntervalMs() { return pollIntervalMs; }
    public void setPollIntervalMs(long pollIntervalMs) { this.pollIntervalMs = pollIntervalMs; }

    public boolean isAutoFetch() { return autoFetch; }
    public void setAutoFetch(boolean autoFetch) { this.autoFetch = autoFetch; }

    public int getLogRetentionDays() { return logRetentionDays; }
    public void setLogRetentionDays(int logRetentionDays) { this.logRetentionDays = Math.max(1, logRetentionDays); }

    public int getHistoryRetentionDays() { return historyRetentionDays; }
    public void setHistoryRetentionDays(int historyRetentionDays) { this.historyRetentionDays = Math.max(1, historyRetentionDays); }

    /** 采样间隔中文显示，例如 60000ms -> "60.0秒/次"。 */
    public String getFormattedInterval() {
        return String.format("%.1f", pollIntervalMs / 1000.0) + "秒/次";
    }
}