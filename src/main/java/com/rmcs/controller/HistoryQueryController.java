package com.rmcs.controller;

import com.rmcs.model.InspectionRecord;
import com.rmcs.repository.InspectionRepository;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 履历查询模态：按日期区间 / 侧别 / 判定 / 关键字从数据库检索检测记录，
 * 统计合格率并支持导出 Excel（.xlsx）。
 */
public class HistoryQueryController {

    @FXML private ComboBox<String> cbSide;
    @FXML private ComboBox<String> cbResult;
    @FXML private TextField tfKeyword;
    @FXML private DatePicker dpStart;
    @FXML private DatePicker dpEnd;
    @FXML private TableView<InspectionRecord> table;
    @FXML private TableColumn<InspectionRecord, String> colTime;
    @FXML private TableColumn<InspectionRecord, String> colSide;
    @FXML private TableColumn<InspectionRecord, String> colRow;
    @FXML private TableColumn<InspectionRecord, String> colPos;
    @FXML private TableColumn<InspectionRecord, String> colProduct;
    @FXML private TableColumn<InspectionRecord, String> colMeasured;
    @FXML private TableColumn<InspectionRecord, String> colStandard;
    @FXML private TableColumn<InspectionRecord, String> colResult;
    @FXML private Label lblTotal;
    @FXML private Label lblPass;
    @FXML private Label lblFail;
    @FXML private Label lblRate;

    private final ObservableList<InspectionRecord> source = FXCollections.observableArrayList();
    private Runnable onCleared;

    @FXML
    public void initialize() {
        cbSide.getItems().addAll("全部", "Y1", "Y2");
        cbSide.getSelectionModel().selectFirst();
        cbResult.getItems().addAll("全部", "仅合格", "仅不合格");
        cbResult.getSelectionModel().selectFirst();
        // 默认查询最近 7 天
        dpEnd.setValue(LocalDate.now());
        dpStart.setValue(LocalDate.now().minusDays(7));

        colTime.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFormattedTime()));
        colSide.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getSide()));
        colRow.setCellValueFactory(d -> new SimpleStringProperty("第" + d.getValue().getRow() + "行"));
        colPos.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getPosition() + "区"));
        colProduct.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getProductName()));
        colMeasured.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFormattedMeasured()));
        colStandard.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFormattedStandard()));
        colResult.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().isResult() ? "合格 ✓" : "不合格 ✗"));
        colResult.setCellFactory(c -> new TextFieldTableCell<InspectionRecord, String>() {
            @Override
            public void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setStyle(""); return; }
                setText(item);
                setStyle(item.startsWith("合格")
                        ? "-fx-text-fill: #22c55e;"
                        : "-fx-text-fill: #ef4444;");
            }
        });

        table.setItems(source);
        table.setPlaceholder(new Label("暂无检测记录"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        refreshStats();
    }

    public void setOnCleared(Runnable onCleared) { this.onCleared = onCleared; }

    /** 打开窗口时从数据库按当前条件加载履历。 */
    public void load() {
        String side = cbSide.getValue();
        side = (side == null || "全部".equals(side)) ? null : side;
        Boolean pass;
        String mode = cbResult.getValue();
        if ("仅合格".equals(mode)) pass = Boolean.TRUE;
        else if ("仅不合格".equals(mode)) pass = Boolean.FALSE;
        else pass = null;
        String kw = tfKeyword.getText() == null ? "" : tfKeyword.getText().trim();
        LocalDateTime start = dpStart.getValue() == null ? null : dpStart.getValue().atStartOfDay();
        LocalDateTime end = dpEnd.getValue() == null ? null : dpEnd.getValue().atTime(23, 59, 59);
        source.setAll(InspectionRepository.query(side, pass, kw, start, end));
        refreshStats();
    }

    @FXML
    public void applyFilter() {
        load();
    }

    @FXML
    public void resetFilter() {
        cbSide.getSelectionModel().selectFirst();
        cbResult.getSelectionModel().selectFirst();
        tfKeyword.clear();
        dpEnd.setValue(LocalDate.now());
        dpStart.setValue(LocalDate.now().minusDays(7));
        load();
    }

    @FXML
    public void clearAll() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "确定要清空全部检测履历吗？此操作不可恢复。", ButtonType.YES, ButtonType.NO);
        confirm.setTitle("清空履历");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        InspectionRepository.clearAll();
        source.clear();
        if (onCleared != null) onCleared.run();
        refreshStats();
    }

    @FXML
    public void exportExcel() {
        if (source.isEmpty()) {
            new Alert(Alert.AlertType.WARNING, "没有可导出的数据", ButtonType.OK).showAndWait();
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("导出检测履历 Excel");
        fc.setInitialFileName("检测履历_" + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".xlsx");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel 文件", "*.xlsx"));
        File file = fc.showSaveDialog(stage());
        if (file == null) return;
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("检测履历");
            org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
            String[] cols = {"时间", "Y1/Y2", "行", "位置", "产品名称", "实测值", "标准值", "判定"};
            for (int i = 0; i < cols.length; i++) header.createCell(i).setCellValue(cols[i]);
            int r = 1;
            for (InspectionRecord rec : source) {
                org.apache.poi.ss.usermodel.Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(rec.getFormattedTime());
                row.createCell(1).setCellValue(rec.getSide());
                row.createCell(2).setCellValue("第" + rec.getRow() + "行");
                row.createCell(3).setCellValue(rec.getPosition() + "区");
                row.createCell(4).setCellValue(rec.getProductName());
                row.createCell(5).setCellValue(rec.getFormattedMeasured());
                row.createCell(6).setCellValue(rec.getFormattedStandard());
                row.createCell(7).setCellValue(rec.isResult() ? "合格" : "不合格");
            }
            for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                wb.write(fos);
            }
            new Alert(Alert.AlertType.INFORMATION,
                    "已导出 " + (r - 1) + " 条履历 → " + file.getName(), ButtonType.OK).showAndWait();
        } catch (Exception e) {
            new Alert(Alert.AlertType.ERROR, "导出失败: " + e.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML
    public void close() {
        Stage s = stage();
        if (s != null) s.close();
    }

    private void refreshStats() {
        int total = source.size();
        long pass = source.stream().filter(InspectionRecord::isResult).count();
        long fail = total - pass;
        double rate = total == 0 ? 0 : pass * 100.0 / total;
        lblTotal.setText("查询结果: " + total + " 条");
        lblPass.setText("合格 " + pass);
        lblFail.setText("不合格 " + fail);
        lblRate.setText(String.format("合格率 %.1f%%", rate));
    }

    private Stage stage() {
        if (table == null || table.getScene() == null) return null;
        return (Stage) table.getScene().getWindow();
    }
}
