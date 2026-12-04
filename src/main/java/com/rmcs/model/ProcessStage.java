package com.rmcs.model;

/** 模板导出的工艺阶段：决定写入模板中的哪一列绿色数据区。 */
public enum ProcessStage {

    ORIGINAL("原始阻值", 0),
    AFTER_5IR("5IR试验后", 1),
    AFTER_100_CYCLE("100cycle后", 2),
    AFTER_500_CYCLE("500cycle后", 3);

    private final String label;
    private final int index;

    ProcessStage(String label, int index) {
        this.label = label;
        this.index = index;
    }

    public String getLabel() { return label; }

    /** 在模板分组内的阶段序号（0~3）。 */
    public int getIndex() { return index; }

    public static ProcessStage fromLabel(String label) {
        for (ProcessStage stage : values()) {
            if (stage.label.equals(label)) return stage;
        }
        return null;
    }

    @Override
    public String toString() { return label; }
}
