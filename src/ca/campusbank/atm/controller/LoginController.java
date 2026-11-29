package ca.campusbank.atm.controller;

import ca.campusbank.atm.MainApp;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.service.AtmException;
import ca.campusbank.atm.service.AtmService;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Login screen: account number, PIN and the Login button. */
public class LoginController {

    private final MainApp app;
    private final AtmService service;

    private final TextField accountField = new TextField();
    private final PasswordField pinField = new PasswordField();
    private final Button loginButton = new Button("Login");
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label status = new Label(" ");

    public LoginController(MainApp app, AtmService service) {
        this.app = app;
        this.service = service;
    }

    public Parent createView() {
        Label bank = new Label("Campus Bank");
        bank.getStyleClass().add("bank-name");
        Label title = new Label("ATM Banking Simulator");
        title.getStyleClass().add("screen-title");
        Label notice = new Label("Educational simulation. Fictional test accounts only.");
        notice.getStyleClass().add("notice");

        accountField.setPromptText("e.g. 20260001");
        pinField.setPromptText("4 digits");
        loginButton.setDefaultButton(true);   // Enter key logs in
        loginButton.getStyleClass().add("primary");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setOnAction(event -> login());

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(12);
        form.addRow(0, new Label("Account number"), accountField);
        form.addRow(1, new Label("PIN"), pinField);
        form.add(loginButton, 1, 2);

        progress.setPrefSize(22, 22);
        progress.setVisible(false);
        HBox statusRow = new HBox(10, progress, status);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(16, title, notice, form, statusRow);
        card.getStyleClass().add("card");
        card.setMaxWidth(420);

        VBox root = new VBox(18, bank, card);
        root.setAlignment(Pos.CENTER);
        root.getStyleClass().add("screen");
        return root;
    }

    private void login() {
        String accountNumber = accountField.getText().trim();
        String pin = pinField.getText();

        // Quick checks on the JavaFX thread: no database needed for these.
        try {
            AtmService.validateLoginInput(accountNumber, pin);
        } catch (AtmException exception) {
            showStatus(exception.getMessage(), "status-failed");
            return;
        }

        // The PIN check needs MySQL, so it runs in a background Task.
        Task<Account> task = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return service.login(accountNumber, pin);
            }
        };
        setBusy(true);
        // onSucceeded and onFailed run on the JavaFX Application Thread, so they may change controls.
        task.setOnSucceeded(event -> {
            setBusy(false);
            app.showDashboard(task.getValue());
        });
        task.setOnFailed(event -> {
            setBusy(false);
            pinField.clear();
            showStatus("Failed: " + Background.messageOf(task.getException()), "status-failed");
        });
        Background.run(task);
    }

    private void setBusy(boolean busy) {
        loginButton.setDisable(busy);
        accountField.setDisable(busy);
        pinField.setDisable(busy);
        progress.setVisible(busy);
        if (busy) {
            showStatus("Processing: checking your account number and PIN...", "status-processing");
        }
    }

    private void showStatus(String text, String styleClass) {
        status.setText(text);
        status.getStyleClass().removeAll("status-processing", "status-success", "status-failed");
        status.getStyleClass().add(styleClass);
    }
}
