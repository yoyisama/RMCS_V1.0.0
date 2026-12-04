package com.rmcs.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 工艺录入记录：工艺名称、工艺地址及创建追溯信息。 */
public class ProcessRecord {

    private static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

    private final String id;
    private final String processName;
    private final String processAddress;
    private final LocalDateTime createdAt;
    private final String creatorName;
    private final String creatorAccount;
    private final String creatorRole;
    private final String templateFile;

    public ProcessRecord(String id, String processName, String processAddress, LocalDateTime createdAt,
                         String creatorName, String creatorAccount, String creatorRole, String templateFile) {
        this.id = id;
        this.processName = processName;
        this.processAddress = processAddress;
        this.createdAt = createdAt;
        this.creatorName = creatorName;
        this.creatorAccount = creatorAccount;
        this.creatorRole = creatorRole;
        this.templateFile = templateFile;
    }

    public String getId() { return id; }

    public String getProcessName() { return processName; }

    public String getProcessAddress() { return processAddress; }

    public String getTemplateFile() { return templateFile; }

    public LocalDateTime getCreatedAt() { return createdAt; }

    public String getFormattedCreatedAt() {
        return createdAt == null ? "" : createdAt.format(DISPLAY_FORMAT);
    }

    public String getCreatorName() { return creatorName; }

    public String getCreatorAccount() { return creatorAccount; }

    public String getCreatorRole() { return creatorRole; }

    /** 创建人展示文案：姓名 + 账号，例如“管理员 (admin)”。 */
    public String getCreatorDisplay() {
        String name = creatorName == null || creatorName.isBlank() ? "未知" : creatorName;
        if (creatorAccount == null || creatorAccount.isBlank()) return name;
        return name + " (" + creatorAccount + ")";
    }

    @Override
    public String toString() {
        return "ProcessRecord{" +
                "id='" + id + '\'' +
                ", processName='" + processName + '\'' +
                ", processAddress='" + processAddress + '\'' +
                ", createdAt=" + createdAt +
                ", templateFile='" + templateFile + '\'' +
                ", creatorDisplay='" + getCreatorDisplay() + '\'' +
                '}';
    }
}
