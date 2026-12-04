package com.rmcs.model;

/** 模板导出时手动录入的批次信息（pnl 号留待 Excel 中手工填写）。 */
public class ProcessExportFields {

    private final String materialCode;
    private final String serialNo;
    private final String cycleNo;

    public ProcessExportFields(String materialCode, String serialNo, String cycleNo) {
        this.materialCode = materialCode;
        this.serialNo = serialNo;
        this.cycleNo = cycleNo;
    }

    public String getMaterialCode() { return materialCode; }

    public String getSerialNo() { return serialNo; }

    public String getCycleNo() { return cycleNo; }
}
