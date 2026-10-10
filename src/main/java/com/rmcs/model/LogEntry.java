package com.rmcs.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 单条动作履历（与原型 LogEntry 对应）。 */
public class LogEntry {

    /** 日志类型：决定日志模块的颜色与样式。 */
    /** 日志类型：SYSTEM=系统日志（程序/配置/会话类），PLC/COM=通讯类，其余为结果类。 */
    public enum LogType { INFO, SYSTEM, PLC, COM, SUCCESS, WARNING, ERROR }

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String id;
    private final LogType type;
    private final LocalDateTime time;
    private final String message;

    public LogEntry(String id, LogType type, String message) {
        this(id, type, message, LocalDateTime.now());
    }

    /** 从数据库还原时使用：保留原始记录时间。 */
    public LogEntry(String id, LogType type, String message, LocalDateTime time) {
        this.id = id;
        this.type = type;
        this.time = time == null ? LocalDateTime.now() : time;
        this.message = message;
    }

    public String getId() { return id; }
    public LogType getType() { return type; }
    public LocalDateTime getTime() { return time; }
    public String getFormattedTime() { return time.format(FMT); }
    public String getMessage() { return message; }
}