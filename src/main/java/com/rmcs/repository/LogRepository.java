package com.rmcs.repository;

import com.rmcs.model.LogEntry;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 系统运行日志持久化：落库与按日期区间/类型/关键字查询。 */
public final class LogRepository {

    private LogRepository() {
    }

    public static void insert(LogEntry e) {
        if (e == null) return;
        LogEntry entry = e;
        DbManager.get().asyncWrite(() -> {
            synchronized (DbManager.LOCK) {
                try (PreparedStatement ps = DbManager.get().connection().prepareStatement(
                        "INSERT INTO system_logs(id,type,message,time) VALUES(?,?,?,?)")) {
                    ps.setString(1, entry.getId());
                    ps.setString(2, entry.getType().name());
                    ps.setString(3, entry.getMessage());
                    ps.setString(4, entry.getTime().toString());
                    ps.executeUpdate();
                } catch (Exception ex) {
                    System.err.println("[RMCS-DB] 日志插入失败: " + ex.getMessage());
                }
            }
        });
    }

    /**
     * 按条件查询日志（结果按时间倒序）。任一条件为 null/空 表示不限制。
     *
     * @param type    日志类型，null 表示全部
     * @param keyword 消息模糊匹配，null 表示不限
     * @param start   起始时间（含），null 表示不限制
     * @param end     结束时间（含），null 表示不限制
     */
    public static List<LogEntry> query(LogEntry.LogType type, String keyword,
                                       LocalDateTime start, LocalDateTime end) {
        List<LogEntry> out = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id,type,message,time FROM system_logs WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (type != null) {
            sql.append(" AND type=?");
            params.add(type.name());
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            sql.append(" AND message LIKE ?");
            params.add("%" + keyword.trim() + "%");
        }
        if (start != null) {
            sql.append(" AND time>=?");
            params.add(start.toString());
        }
        if (end != null) {
            sql.append(" AND time<=?");
            params.add(end.toString());
        }
        sql.append(" ORDER BY time DESC");
        synchronized (DbManager.LOCK) {
            try (PreparedStatement ps = DbManager.get().connection().prepareStatement(sql.toString())) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new LogEntry(
                                rs.getString("id"),
                                LogEntry.LogType.valueOf(rs.getString("type")),
                                rs.getString("message"),
                                LocalDateTime.parse(rs.getString("time"))));
                    }
                }
            } catch (Exception ex) {
                System.err.println("[RMCS-DB] 日志查询失败: " + ex.getMessage());
            }
        }
        return out;
    }

    /** 清空全部日志（谨慎调用，配合二次确认）。 */
    public static void clearAll() {
        synchronized (DbManager.LOCK) {
            try (Statement st = DbManager.get().connection().createStatement()) {
                st.executeUpdate("DELETE FROM system_logs");
            } catch (Exception ex) {
                System.err.println("[RMCS-DB] 日志清空失败: " + ex.getMessage());
            }
        }
    }
}
