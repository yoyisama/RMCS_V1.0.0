package com.rmcs.controller;

import com.rmcs.model.MatrixCell;
import com.rmcs.model.WorkPos;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.RowConstraints;

import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * 单侧作业矩阵（Y1 或 Y2）：2 列左右分布、共 15 行。
 * 行高全部按百分比划分（fitToHeight），15 行无滚动完整显示。
 */
public class WorkMatrixSideController implements Initializable {

    @FXML private GridPane grid;
    @FXML private Label lblTitle, lblProduct;

    private final Map<String, Label> cells = new HashMap<>();
    private String side;
    private boolean built;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // 网格在 setSide 后构建（需要知道侧别）
    }

    /** 设置本卡片所属侧别（"Y1" / "Y2"）并构建行×列网格。 */
    public void setSide(String side) {
        if (side == null || side.equals(this.side) && built) return;
        this.side = side;
        if (lblTitle != null) {
            lblTitle.setText("执行作业 · " + side);
        }
        build();
    }

    private void build() {
        int rows = WorkPos.getRows(); // 15 行
        int cols = WorkPos.getCols(); // 2 列（第一列/第二列）
        grid.getChildren().clear();
        grid.getColumnConstraints().clear();
        grid.getRowConstraints().clear();
        cells.clear();

        // 列：行标签 18% | 每列拆「左/右」两个子列，共 cols*2 列
        ColumnConstraints c0 = new ColumnConstraints(); c0.setPercentWidth(18);
        grid.getColumnConstraints().add(c0);
        double dataW = (100.0 - 18) / (cols * 2);
        for (int i = 0; i < cols * 2; i++) {
            ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(dataW);
            grid.getColumnConstraints().add(c);
        }

        // 行高全部按百分比划分：2 行表头 + 15 行数据，固定铺满、无滚动
        RowConstraints h1 = new RowConstraints(); h1.setPercentHeight(100.0 / (rows + 2) * 1.2);
        RowConstraints h2 = new RowConstraints(); h2.setPercentHeight(100.0 / (rows + 2) * 0.9);
        grid.getRowConstraints().addAll(h1, h2);
        for (int i = 0; i < rows; i++) {
            RowConstraints rc = new RowConstraints();
            rc.setPercentHeight(100.0 / (rows + 2));
            grid.getRowConstraints().add(rc);
        }

        // 表头第一行：侧别标识 | 第一列(跨2) | 第二列(跨2)...
        addHead(side, 0, 0, 1);
        for (int c = 1; c <= cols; c++) {
            addHead("第" + WorkPos.cnCol(c) + "列", (c - 1) * 2 + 1, 0, 2);
        }
        // 表头第二行：行 | 每列下的 左 / 右
        addHead("行", 0, 1, 1);
        for (int c = 1; c <= cols; c++) {
            addHead("左", (c - 1) * 2 + 1, 1, 1);
            addHead("右", (c - 1) * 2 + 2, 1, 1);
        }

        for (int row = 1; row <= rows; row++) {
            Label rowLbl = new Label(WorkPos.rowName(row));
            rowLbl.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            rowLbl.setMinHeight(0); // 允许行高被百分比压缩，保证 15 行全部可见
            rowLbl.getStyleClass().add("matrix-head");
            grid.add(rowLbl, 0, row + 1);

            for (int col = 1; col <= cols; col++) {
                for (String lr : new String[]{"左", "右"}) {
                    WorkPos pos = new WorkPos(side, col, lr, row);
                    Label cell = new Label("---");
                    cell.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
                    cell.setMinHeight(0);
                    cell.getStyleClass().addAll("matrix-cell", "matrix-cell-dash");
                    grid.add(cell, (col - 1) * 2 + ("左".equals(lr) ? 1 : 2), row + 1);
                    cells.put(pos.key(), cell);
                }
            }
        }
        grid.setMinHeight(0);
        built = true;
    }

    /** 矩阵规模（行/列数）变更后调用：重建网格。 */
    public void rebuild() {
        built = false;
        if (side != null) build();
    }

    private void addHead(String text, int col, int row, int span) {
        Label l = new Label(text);
        l.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        l.setMinHeight(0);
        l.getStyleClass().add("matrix-col-head");
        GridPane.setColumnSpan(l, span);
        grid.add(l, col, row);
    }

    /** 更新本侧指定位置的单元格（非本侧的位置直接忽略）。 */
    public void setCell(WorkPos pos, MatrixCell cell) {
        if (pos == null || cell == null || side == null || !built) return;
        if (!side.equals(pos.getSide())) return;
        Label lbl = cells.get(pos.key());
        if (lbl == null) return;
        Platform.runLater(() -> {
            lbl.getStyleClass().removeAll("matrix-cell-pass", "matrix-cell-fail", "matrix-cell-active", "matrix-cell-dash");
            if (cell.isTesting()) {
                lbl.getStyleClass().add("matrix-cell-active");
                lbl.setText("· · ·");
            } else if (cell.getValue() == null) {
                lbl.getStyleClass().add("matrix-cell-dash");
                lbl.setText("---");
            } else {
                boolean pass = Boolean.TRUE.equals(cell.getResult());
                lbl.getStyleClass().add(pass ? "matrix-cell-pass" : "matrix-cell-fail");
                lbl.setText(String.format("%.3f", cell.getValue()));
            }
        });
    }

    public void clearAll() {
        if (side == null) return;
        for (int col = 1; col <= WorkPos.getCols(); col++) {
            for (String lr : new String[]{"左", "右"}) {
                for (int row = 1; row <= WorkPos.getRows(); row++) {
                    setCell(new WorkPos(side, col, lr, row), new MatrixCell(null, null, false));
                }
            }
        }
    }

    /** 更新当前产品名称（来自 PLC DB36 产品名）。 */
    public void setProductName(String name) {
        if (lblProduct == null) return;
        lblProduct.setText(name == null || name.isBlank() ? "" : ("产品: " + name));
    }
}
