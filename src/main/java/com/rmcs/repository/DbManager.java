package com.rmcs.repository;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * SQLite 嵌入式数据库管理器（单例）。
 * 数据库文件位于运行目录下的 data/rmcs.db，随绿色 exe 一起拷贝即带数据，无需任何外部服务。
 * 所有读写通过共享锁 {@link #LOCK} 串行化，避免 SQLite 单连接并发写冲突。
 */
public final class DbManager {

    /** 所有 DB 读写共享此锁，确保单连接串行访问。 */
    public static final Object LOCK = new Object();

    private static final DbManager INSTANCE = new DbManager();

    private Connection conn;

    /** 单线程写队列：把落库动作从 UI/业务线程剥离，避免高频日志阻塞界面。 */
    private final java.util.concurrent.ExecutorService writer =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "rmcs-db-writer");
                t.setDaemon(true);
                return t;
            });

    private DbManager() {
        try {
            // 显式注册驱动，规避 shaded jar 下 ServiceLoader 可能失效的情况
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException ignored) {
            }
            File dir = new File("data");
            if (!dir.exists() && !dir.mkdirs()) {
                System.err.println("[RMCS-DB] 无法创建 data 目录");
            }
            conn = DriverManager.getConnection("jdbc:sqlite:data/rmcs.db");
            conn.setAutoCommit(true);
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute(
                        "CREATE TABLE IF NOT EXISTS inspection_records (" +
                        "id TEXT, side TEXT, col INTEGER, lr TEXT, row INTEGER, " +
                        "product_name TEXT, measured REAL, standard REAL, result INTEGER, time TEXT)");
                st.execute(
                        "CREATE TABLE IF NOT EXISTS system_logs (" +
                        "id TEXT, type TEXT, message TEXT, time TEXT)");
                st.execute(
                        "CREATE TABLE IF NOT EXISTS process_records (" +
                        "id TEXT PRIMARY KEY, process_name TEXT NOT NULL, process_address TEXT NOT NULL, " +
                        "created_at TEXT NOT NULL, creator_name TEXT, creator_account TEXT, creator_role TEXT, " +
                        "template_file TEXT)");
                boolean hasTemplateFile = false;
                try (ResultSet rs = st.executeQuery("PRAGMA table_info(process_records)")) {
                    while (rs.next()) {
                        if ("template_file".equalsIgnoreCase(rs.getString("name"))) {
                            hasTemplateFile = true;
                            break;
                        }
                    }
                }
                if (!hasTemplateFile) {
                    st.execute("ALTER TABLE process_records ADD COLUMN template_file TEXT");
                    st.execute("UPDATE process_records SET template_file='一个点模板' " +
                            "WHERE template_file IS NULL OR template_file=''");
                }
                st.execute("CREATE INDEX IF NOT EXISTS idx_insp_time ON inspection_records(time)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_log_time ON system_logs(time)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_process_created_at ON process_records(created_at)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_process_name ON process_records(process_name)");
            }
            System.out.println("[RMCS-DB] 数据库已初始化: data/rmcs.db");
        } catch (Exception e) {
            System.err.println("[RMCS-DB] 初始化失败: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static DbManager get() {
        return INSTANCE;
    }

    public Connection connection() {
        return conn;
    }

    /**
     * 提交一个写任务到后台单线程队列（异步执行，不阻塞调用方）。
     * 查询操作仍走 {@link #LOCK} 同步，保证读写不互相穿插。
     */
    public void asyncWrite(Runnable task) {
        try {
            writer.submit(task);
        } catch (Exception e) {
            // 极端情况下队列满/已关闭：降级为同步执行，保证数据不丢
            try {
                task.run();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 留存清理：删除早于保留天数的记录。
     * 日志至少保留 logRetentionDays 天（默认 7，满足"至少一周"），履历保留 historyRetentionDays 天。
     */
    public void purge(int logRetentionDays, int historyRetentionDays) {
        synchronized (LOCK) {
            try {
                String logCut = java.time.LocalDateTime.now().minusDays(logRetentionDays).toString();
                String hisCut = java.time.LocalDateTime.now().minusDays(historyRetentionDays).toString();
                try (Statement st = conn.createStatement()) {
                    int a = st.executeUpdate("DELETE FROM system_logs WHERE time < '" + logCut + "'");
                    int b = st.executeUpdate("DELETE FROM inspection_records WHERE time < '" + hisCut + "'");
                    if (a > 0 || b > 0) {
                        System.out.println("[RMCS-DB] 清理过期数据：日志 " + a + " 条，履历 " + b + " 条");
                    }
                }
            } catch (Exception e) {
                System.err.println("[RMCS-DB] 留存清理失败: " + e.getMessage());
            }
        }
    }

    public void close() {
        synchronized (LOCK) {
            try {
                writer.shutdown();
                writer.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
            try {
                if (conn != null) conn.close();
            } catch (Exception ignored) {
            }
        }
    }
}
