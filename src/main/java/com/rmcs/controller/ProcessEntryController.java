package com.rmcs.controller;

import com.rmcs.model.AuthUser;
import com.rmcs.model.ProcessRecord;
import com.rmcs.repository.ProcessEntryRepository;
import com.rmcs.service.ProcessTemplateCatalog;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.time.LocalDateTime;
import java.util.UUID;

/** 工艺录入模态：录入工艺名称/地址，并自动记录创建时间与创建人。 */
public class ProcessEntryController {

    @FXML private TextField tfProcessName;
    @FXML private TextArea tfProcessAddress;
    @FXML private ComboBox<String> cbTemplate;
    @FXML private Label lblCreator;
    @FXML private Label lblCreatedAt;
    @FXML private Label lblMessage;

    private AuthUser user;
    private Runnable onSaved;

    @FXML
    public void initialize() {
        if (cbTemplate != null) {
            cbTemplate.getItems().setAll(ProcessTemplateCatalog.names());
            cbTemplate.getSelectionModel().selectFirst();
        }
        if (lblCreator != null) lblCreator.setText("未登录");
        if (lblCreatedAt != null) lblCreatedAt.setText("保存时自动生成");
        hideMessage();
        if (tfProcessName != null) tfProcessName.setOnAction(e -> save());
    }

    /** 由主控制器注入当前登录操作员。 */
    public void bind(AuthUser user) {
        this.user = user;
        if (lblCreator != null) {
            lblCreator.setText(user == null ? "未登录"
                    : (safe(user.getName()) + " (" + safe(user.getUsername()) + ")"));
        }
    }

    public void setOnSaved(Runnable onSaved) {
        this.onSaved = onSaved;
    }

    @FXML
    public void save() {
        String name = tfProcessName.getText() == null ? "" : tfProcessName.getText().trim();
        String address = tfProcessAddress.getText() == null ? "" : tfProcessAddress.getText().trim();
        if (name.isEmpty()) {
            showMessage("请填写工艺名称", true);
            tfProcessName.requestFocus();
            return;
        }
        if (address.isEmpty()) {
            showMessage("请填写工艺地址", true);
            tfProcessAddress.requestFocus();
            return;
        }
        String template = cbTemplate == null ? null : cbTemplate.getValue();
        if (template == null || template.isBlank()) {
            showMessage("请选择绑定模板", true);
            if (cbTemplate != null) cbTemplate.requestFocus();
            return;
        }

        String creatorName = user == null || safe(user.getName()).isEmpty() ? "未登录" : user.getName();
        String creatorAccount = user == null ? "" : safe(user.getUsername());
        String creatorRole = user == null ? "" : safe(user.getRole());
        ProcessRecord rec = new ProcessRecord(
                UUID.randomUUID().toString(), name, address, LocalDateTime.now(),
                creatorName, creatorAccount, creatorRole, template);

        if (!ProcessEntryRepository.insert(rec)) {
            showMessage("保存失败，请检查数据库文件是否可写", true);
            return;
        }

        lblCreatedAt.setText(rec.getFormattedCreatedAt());
        showMessage("已保存：" + name + " · " + template + " · " + rec.getFormattedCreatedAt(), false);
        tfProcessName.clear();
        tfProcessAddress.clear();
        tfProcessName.requestFocus();
        if (onSaved != null) onSaved.run();
    }

    @FXML
    public void clearForm() {
        tfProcessName.clear();
        tfProcessAddress.clear();
        if (cbTemplate != null && !cbTemplate.getItems().isEmpty()) cbTemplate.getSelectionModel().selectFirst();
        lblCreatedAt.setText("保存时自动生成");
        hideMessage();
        tfProcessName.requestFocus();
    }

    @FXML
    public void close() {
        Stage stage = (Stage) tfProcessName.getScene().getWindow();
        stage.close();
    }

    private void showMessage(String text, boolean error) {
        lblMessage.setText(text);
        lblMessage.setVisible(true);
        lblMessage.setManaged(true);
        lblMessage.getStyleClass().setAll(error ? "txt-danger" : "txt-accent");
    }

    private void hideMessage() {
        if (lblMessage == null) return;
        lblMessage.setText("");
        lblMessage.setVisible(false);
        lblMessage.setManaged(false);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
