package com.rmcs.repository;

import com.rmcs.model.ProcessRecord;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 工艺录入持久化：保存工艺名称、工艺地址与创建追溯信息，并支持后续查询。 */
public final class ProcessEntryRepository {

    private ProcessEntryRepository() {
    }

    /** 同步落库，确保界面提示“已保存”时记录已经提交到 SQLite。 */
    public static boolean insert(ProcessRecord rec) {
        if (rec == null || isBlank(rec.getProcessName()) || isBlank(rec.getProcessAddress())) return false;
        synchronized (DbManager.LOCK) {
            try (PreparedStatement ps = DbManager.get().connection().prepareStatement(
                    "INSERT INTO process_records(id,process_name,process_address,created_at," +
                            "creator_name,creator_account,creator_role,template_file) VALUES(?,?,?,?,?,?,?,?)")) {
                ps.setString(1, emptyIfNull(rec.getId()));
                ps.setString(2, rec.getProcessName().trim());
                ps.setString(3, rec.getProcessAddress().trim());
                ps.setString(4, rec.getCreatedAt() == null
                        ? LocalDateTime.now().toString() : rec.getCreatedAt().toString());
                ps.setString(5, emptyIfNull(rec.getCreatorName()));
                ps.setString(6, emptyIfNull(rec.getCreatorAccount()));
                ps.setString(7, emptyIfNull(rec.getCreatorRole()));
                ps.setString(8, emptyIfNull(rec.getTemplateFile()));
                return ps.executeUpdate() > 0;
            } catch (Exception e) {
                System.err.println("[RMCS-DB] 工艺录入保存失败: " + e.getMessage());
                return false;
            }
        }
    }

    /**
     * 查询工艺录入记录（按创建时间倒序）。
     *
     * @param keyword 工艺名称/工艺地址/创建人/账号模糊匹配，null 或空表示不限
     * @param start   起始创建时间（含），null 表示不限
     * @param end     结束创建时间（含），null 表示不限
     */
    public static List<ProcessRecord> query(String keyword, LocalDateTime start, LocalDateTime end) {
        List<ProcessRecord> out = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id,process_name,process_address,created_at,creator_name,creator_account,creator_role,template_file " +
                        "FROM process_records WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (!isBlank(keyword)) {
            String kw = "%" + keyword.trim() + "%";
            sql.append(" AND (process_name LIKE ? OR process_address LIKE ?" +
                    " OR creator_name LIKE ? OR creator_account LIKE ?)");
            params.add(kw);
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
        if (start != null) {
            sql.append(" AND created_at>=?");
            params.add(start.toString());
        }
        if (end != null) {
            sql.append(" AND created_at<=?");
            params.add(end.toString());
        }
        sql.append(" ORDER BY created_at DESC");

        synchronized (DbManager.LOCK) {
            try (PreparedStatement ps = DbManager.get().connection().prepareStatement(sql.toString())) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new ProcessRecord(
                                rs.getString("id"),
                                rs.getString("process_name"),
                                rs.getString("process_address"),
                                parseTime(rs.getString("created_at")),
                                rs.getString("creator_name"),
                                rs.getString("creator_account"),
                                rs.getString("creator_role"),
                                rs.getString("template_file")));
                    }
                }
            } catch (Exception e) {
                System.err.println("[RMCS-DB] 工艺录入查询失败: " + e.getMessage());
            }
        }
        return out;
    }

    private static LocalDateTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDateTime.parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }
}
