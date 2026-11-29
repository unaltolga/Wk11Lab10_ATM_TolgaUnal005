package ca.campusbank.atm.controller;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import ca.campusbank.atm.MainApp;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.model.BankTransaction;
import ca.campusbank.atm.model.TransactionType;
import ca.campusbank.atm.service.AtmException;
import ca.campusbank.atm.service.AtmService;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

/** The ATM dashboard: balance, deposit, withdraw, refresh, history, concurrency test and logout. */
public class DashboardController {

    private static final DateTimeFormatter TABLE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter CLOCK_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final MainApp app;
    private final AtmService service;
    private Account account;

    private final Label balanceLabel = new Label();
    private final Label clockLabel = new Label();
    private final TextField amountField = new TextField();
    private final Button depositButton = new Button("Deposit");
    private final Button withdrawButton = new Button("Withdraw");
    private final Button refreshButton = new Button("Refresh Balance");
    private final Button historyButton = new Button("Transaction History");
    private final Button concurrencyButton = new Button("Concurrency Test");
    private final Button logoutButton = new Button("Logout");
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label status = new Label("Ready.");
    private final TableView<BankTransaction> historyTable = new TableView<>();
    private final Label historyPlaceholder = new Label("Loading transactions...");
    private Timeline clock;

    public DashboardController(MainApp app, AtmService service, Account account) {
        this.app = app;
        this.service = service;
        this.account = account;
    }

    public Parent createView() {
        // ---- header: customer, masked account number, a live clock and Logout
        Label welcome = new Label("Welcome, " + account.customerName());
        welcome.getStyleClass().add("screen-title");
        Label number = new Label("Account " + account.maskedNumber());
        number.getStyleClass().add("muted");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        clockLabel.getStyleClass().add("clock");
        HBox header = new HBox(14, new VBox(2, welcome, number), spacer, clockLabel, logoutButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("header");

        // ---- balance card
        Label balanceTitle = new Label("Current balance");
        balanceTitle.getStyleClass().add("muted");
        balanceLabel.getStyleClass().add("balance");
        VBox balanceCard = new VBox(6, balanceTitle, balanceLabel, refreshButton);
        balanceCard.getStyleClass().add("card");

        // ---- deposit / withdraw card
        Label amountTitle = new Label("Amount (CAD)");
        amountTitle.getStyleClass().add("muted");
        amountField.setPromptText("e.g. 50.00");
        amountField.setPrefColumnCount(10);
        depositButton.getStyleClass().add("primary");
        withdrawButton.getStyleClass().add("primary");
        Label hint = new Label("Positive amount, at most two decimals, up to $10,000.00.");
        hint.getStyleClass().add("hint");
        VBox moneyCard = new VBox(8, amountTitle, new HBox(10, amountField, depositButton, withdrawButton), hint);
        moneyCard.getStyleClass().add("card");
        HBox.setHgrow(moneyCard, Priority.ALWAYS);

        HBox cards = new HBox(16, balanceCard, moneyCard);

        // ---- status bar: Processing / Successful / Failed
        progress.setPrefSize(20, 20);
        progress.setVisible(false);
        HBox statusBar = new HBox(10, progress, status);
        statusBar.setAlignment(Pos.CENTER_LEFT);
        statusBar.getStyleClass().add("status-bar");

        // ---- history
        Label historyTitle = new Label("Transaction history (newest first)");
        historyTitle.getStyleClass().add("section-title");
        Region historySpacer = new Region();
        HBox.setHgrow(historySpacer, Priority.ALWAYS);
        HBox historyHeader = new HBox(10, historyTitle, historySpacer, historyButton, concurrencyButton);
        historyHeader.setAlignment(Pos.CENTER_LEFT);
        buildHistoryTable();
        VBox.setVgrow(historyTable, Priority.ALWAYS);
        VBox historyCard = new VBox(10, historyHeader, historyTable);
        historyCard.getStyleClass().add("card");
        VBox.setVgrow(historyCard, Priority.ALWAYS);

        // ---- actions
        depositButton.setOnAction(event -> runTransaction(TransactionType.DEPOSIT));
        withdrawButton.setOnAction(event -> runTransaction(TransactionType.WITHDRAWAL));
        refreshButton.setOnAction(event -> refreshBalance());
        historyButton.setOnAction(event -> loadHistory(true));
        concurrencyButton.setOnAction(event -> openConcurrencyTest());
        logoutButton.setOnAction(event -> logout());

        VBox root = new VBox(16, header, cards, statusBar, historyCard);
        root.getStyleClass().add("screen");
        showBalance();
        startClock();
        loadHistory(false);
        return root;
    }

    // ------------------------------------------------------------------ operations (each one is a background Task)

    private void runTransaction(TransactionType type) {
        BigDecimal amount;
        try {
            amount = AtmService.parseAmount(amountField.getText());   // validation only, no database
        } catch (AtmException exception) {
            showStatus("Failed: " + exception.getMessage(), "status-failed");
            return;
        }
        boolean deposit = type == TransactionType.DEPOSIT;
        Task<BankTransaction> task = new Task<>() {
            @Override
            protected BankTransaction call() throws Exception {
                // Runs on a worker thread: JDBC must not block the JavaFX Application Thread.
                return deposit ? service.deposit(account.accountId(), amount)
                        : service.withdraw(account.accountId(), amount);
            }
        };
        setBusy(true, "Processing: " + (deposit ? "depositing " : "withdrawing ") + Money.format(amount) + "...");
        task.setOnSucceeded(event -> {
            // Back on the JavaFX Application Thread: safe to update the controls.
            setBusy(false, null);
            BankTransaction done = task.getValue();
            account = account.withBalance(done.balanceAfter());
            showBalance();
            amountField.clear();
            showStatus("Successful: " + (deposit ? "deposited " : "withdrew ") + Money.format(done.amount())
                    + ". New balance " + Money.format(done.balanceAfter()) + ".", "status-success");
            loadHistory(false);
        });
        task.setOnFailed(event -> {
            setBusy(false, null);
            showStatus("Failed: " + Background.messageOf(task.getException()), "status-failed");
        });
        Background.run(task);
    }

    private void refreshBalance() {
        Task<Account> task = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return service.refresh(account.accountId());
            }
        };
        setBusy(true, "Processing: reading your balance...");
        task.setOnSucceeded(event -> {
            setBusy(false, null);
            account = task.getValue();
            showBalance();
            showStatus("Successful: balance updated at " + LocalTime.now().format(CLOCK_TIME) + ".", "status-success");
        });
        task.setOnFailed(event -> {
            setBusy(false, null);
            showStatus("Failed: " + Background.messageOf(task.getException()), "status-failed");
        });
        Background.run(task);
    }

    /** Loads the history. With announce=true the status bar reports the result (Transaction History button). */
    private void loadHistory(boolean announce) {
        Task<List<BankTransaction>> task = new Task<>() {
            @Override
            protected List<BankTransaction> call() throws Exception {
                return service.history(account.accountId());
            }
        };
        historyPlaceholder.setText("Loading transactions...");
        if (announce) {
            setBusy(true, "Processing: loading your transaction history...");
        }
        task.setOnSucceeded(event -> {
            List<BankTransaction> rows = task.getValue();
            historyTable.setItems(FXCollections.observableArrayList(rows));
            historyPlaceholder.setText("No transactions yet.");
            if (announce) {
                setBusy(false, null);
                showStatus("Successful: " + rows.size() + " transaction(s) loaded.", "status-success");
            }
        });
        task.setOnFailed(event -> {
            historyPlaceholder.setText("The history could not be loaded.");
            if (announce) {
                setBusy(false, null);
            }
            showStatus("Failed: " + Background.messageOf(task.getException()), "status-failed");
        });
        Background.run(task);
    }

    private void openConcurrencyTest() {
        Window owner = balanceLabel.getScene().getWindow();
        new ConcurrencyTestController(service, account).show(owner, () -> {
            refreshBalance();
            loadHistory(false);
        });
    }

    private void logout() {
        if (clock != null) {
            clock.stop();
        }
        app.showLogin();
    }

    // ------------------------------------------------------------------ helpers (JavaFX thread only)

    private void buildHistoryTable() {
        TableColumn<BankTransaction, Long> idColumn = new TableColumn<>("ID");
        idColumn.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().transactionId()));
        TableColumn<BankTransaction, String> timeColumn = new TableColumn<>("Date / time");
        timeColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().time().format(TABLE_TIME)));
        TableColumn<BankTransaction, String> typeColumn = new TableColumn<>("Type");
        typeColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().type().name()));
        TableColumn<BankTransaction, String> amountColumn = new TableColumn<>("Amount");
        amountColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(
                (row.getValue().type() == TransactionType.DEPOSIT ? "+ " : "- ") + Money.format(row.getValue().amount())));
        TableColumn<BankTransaction, String> balanceColumn = new TableColumn<>("Balance after");
        balanceColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(Money.format(row.getValue().balanceAfter())));

        idColumn.setPrefWidth(70);
        timeColumn.setPrefWidth(190);
        typeColumn.setPrefWidth(130);
        amountColumn.setPrefWidth(150);
        balanceColumn.setPrefWidth(150);
        historyTable.getColumns().setAll(List.of(idColumn, timeColumn, typeColumn, amountColumn, balanceColumn));
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        historyTable.setPlaceholder(historyPlaceholder);
    }

    private void showBalance() {
        balanceLabel.setText(Money.format(account.balance()));
    }

    /** A clock that ticks every second. It keeps moving while a database operation runs: the UI is responsive. */
    private void startClock() {
        clockLabel.setText(LocalTime.now().format(CLOCK_TIME));
        clock = new Timeline(new KeyFrame(Duration.seconds(1),
                event -> clockLabel.setText(LocalTime.now().format(CLOCK_TIME))));
        clock.setCycleCount(Animation.INDEFINITE);
        clock.play();
    }

    /** Disables the action buttons while a request runs, so the same request is not sent twice. */
    private void setBusy(boolean busy, String message) {
        for (Button button : List.of(depositButton, withdrawButton, refreshButton, historyButton,
                concurrencyButton, logoutButton)) {
            button.setDisable(busy);
        }
        progress.setVisible(busy);
        if (busy) {
            showStatus(message, "status-processing");
        }
    }

    private void showStatus(String text, String styleClass) {
        status.setText(text);
        status.getStyleClass().removeAll("status-processing", "status-success", "status-failed");
        status.getStyleClass().add(styleClass);
    }
}
