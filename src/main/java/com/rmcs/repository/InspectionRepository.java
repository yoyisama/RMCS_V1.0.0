package com.rmcs.repository;

import com.rmcs.model.InspectionRecord;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 检测履历持久化：落库与按日期区间/侧别/结果/关键字查询。 */
public final class InspectionRepository {

    private InspectionRepository() {
    }

    public static void insert(InspectionRecord r) {
        if (r == null) return;
        InspectionRecord rec = r;
        DbManager.get().asyncWrite(() -> {
            synchronized (DbManager.LOCK) {
                try (PreparedStatement ps = DbManager.get().connection().prepareStatement(
                        "INSERT INTO inspection_records(id,side,col,lr,row,product_name,measured,standard,result,time) " +
                        "VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, rec.getId());
                    ps.setString(2, rec.getSide());
                    ps.setInt(3, rec.getCol());
                    ps.setString(4, rec.getLr());
                    ps.setInt(5, rec.getRow());
                    ps.setString(6, rec.getProductName());
                    ps.setDouble(7, rec.getMeasuredValue());
                    ps.setDouble(8, rec.getStandardValue());
                    ps.setInt(9, rec.isResult() ? 1 : 0);
                    ps.setString(10, rec.getTime().toString());
                    ps.executeUpdate();
                } catch (Exception e) {
                    System.err.println("[RMCS-DB] 履历插入失败: " + e.getMessage());
                }
            }
        });
    }

    /**
     * 按条件查询履历（结果按时间倒序）。任一条件为 null/空 表示不限制。
     *
     * @param side    侧别 "Y1"/"Y2"，null 表示全部
     * @param pass    结果 true=合格 false=不合格，null 表示全部
     * @param keyword 产品名/左右/侧别模糊匹配，null 表示不限
     * @param start   起始时间（含），null 表示不限制
     * @param end     结束时间（含），null 表示不限制
     */
    public static List<InspectionRecord> query(String side, Boolean pass, String keyword,
                                               LocalDateTime start, LocalDateTime end) {
        List<InspectionRecord> out = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id,side,col,lr,row,product_name,measured,standard,result,time " +
                "FROM inspection_records WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (side != null && !side.isEmpty()) {
            sql.append(" AND side=?");
            params.add(side);
        }
        if (pass != null) {
            sql.append(" AND result=?");
            params.add(pass ? 1 : 0);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            String kw = "%" + keyword.trim() + "%";
            sql.append(" AND (product_name LIKE ? OR lr LIKE ? OR side LIKE ?)");
            params.add(kw);
            params.add(kw);
            params.add(kw);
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
                        out.add(new InspectionRecord(
                                rs.getString("id"),
                                rs.getString("side"),
                                rs.getInt("col"),
                                rs.getString("lr"),
                                rs.getInt("row"),
                                rs.getString("product_name"),
                                rs.getDouble("measured"),
                                rs.getDouble("standard"),
                                rs.getInt("result") == 1,
                                LocalDateTime.parse(rs.getString("time"))));
                    }
                }
            } catch (Exception e) {
                System.err.println("[RMCS-DB] 履历查询失败: " + e.getMessage());
            }
        }
        return out;
    }

    /** 清空全部履历（谨慎调用，配合二次确认）。 */
    public static void clearAll() {
        synchronized (DbManager.LOCK) {
            try (Statement st = DbManager.get().connection().createStatement()) {
                st.executeUpdate("DELETE FROM inspection_records");
            } catch (Exception e) {
                System.err.println("[RMCS-DB] 履历清空失败: " + e.getMessage());
            }
        }
    }
}
