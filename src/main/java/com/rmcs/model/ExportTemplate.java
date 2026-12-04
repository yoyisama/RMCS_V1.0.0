package com.rmcs.model;

/**
 * 导出模板：标签显示在「模板选择」下拉框；资源为内置 Excel 模板。
 * stageColumns 按「错孔 / 叠孔」分组，每组 4 列对应四个工艺阶段。
 */
public enum ExportTemplate {

    ALIGNMENT("错孔", "一个点模板", new int[][]{{1, 3, 5, 7}}),
    ALIGNMENT_WITH_STACK("错孔与叠孔", "两个点模板", new int[][]{{1, 3, 5, 7}, {9, 11, 13, 15}});

    private final String label;
    private final String resource;
    private final int[][] stageColumns;

    ExportTemplate(String label, String resource, int[][] stageColumns) {
        this.label = label;
        this.resource = resource;
        this.stageColumns = stageColumns;
    }

    public String getLabel() { return label; }

    public String getResource() { return resource; }

    public int groupCount() { return stageColumns.length; }

    /** 指定分组、指定工艺阶段对应的 Excel 列索引（0 起）。 */
    public int column(int groupIndex, ProcessStage stage) {
        return stageColumns[groupIndex][stage.getIndex()];
    }

    /** 表头写入列：物资编码 / 流水号 / 周期号。 */
    public int[] headerColumns() { return new int[]{1, 4, 7}; }

    public static ExportTemplate fromLabel(String label) {
        for (ExportTemplate template : values()) {
            if (template.label.equals(label)) return template;
        }
        return null;
    }

    @Override
    public String toString() { return label; }
}
