package ca.campusbank.atm.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CountDownLatch;

import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.model.BankTransaction;
import ca.campusbank.atm.service.AtmException;
import ca.campusbank.atm.service.AtmService;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * Required concurrency demonstration: two worker threads withdraw from the same account at the
 * same moment, and together they ask for more than the balance. Because each withdrawal locks
 * the account row (SELECT ... FOR UPDATE) inside a transaction, the second one waits, then sees
 * the new balance and is rejected. The final balance is never negative.
 */
public class ConcurrencyTestController {

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /** Result of one worker, created on the worker thread and shown on the JavaFX thread. */
    private record WorkerResult(String worker, String thread, BigDecimal amount, boolean success,
            String message, double seconds) {
    }

    private final AtmService service;
    private final Account account;

    private final Label startLabel = new Label("Starting balance: loading...");
    private final TextField amountA = new TextField();
    private final TextField amountB = new TextField();
    private final Button runButton = new Button("Run both withdrawals together");
    private final TextArea log = new TextArea();
    private final Label verdict = new Label(" ");

    private BigDecimal startingBalance;
    private int finishedWorkers;
    private BigDecimal successfulTotal;

    public ConcurrencyTestController(AtmService service, Account account) {
        this.service = service;
        this.account = account;
    }

    /** Opens the test window. onClose runs when the window is closed (the dashboard reloads). */
    public void show(Window owner, Runnable onClose) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.setTitle("Campus Bank ATM - Concurrency Test");
        Scene scene = new Scene(createView(), 680, 600);
        scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        stage.setScene(scene);
        stage.setOnHidden(event -> onClose.run());
        stage.show();
    }

    /** Builds the content of the window and starts reading the starting balance. */
    public Parent createView() {
        Label title = new Label("Concurrent withdrawal test");
        title.getStyleClass().add("screen-title");
        Label explain = new Label("Two worker threads withdraw from account " + account.maskedNumber()
                + " at the same moment. Together they ask for more than the balance. "
                + "The row lock (SELECT ... FOR UPDATE) makes the second request wait for the first one, "
                + "so the account can never become negative.");
        explain.setWrapText(true);

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.addRow(0, new Label("Withdrawal A"), amountA);
        form.addRow(1, new Label("Withdrawal B"), amountB);
        runButton.getStyleClass().add("primary");
        runButton.setDisable(true);
        runButton.setOnAction(event -> runTest());

        log.setEditable(false);
        log.setWrapText(true);
        log.getStyleClass().add("log");
        VBox.setVgrow(log, Priority.ALWAYS);
        verdict.getStyleClass().add("section-title");

        VBox root = new VBox(12, title, explain, startLabel, form, runButton, log, verdict);
        root.getStyleClass().add("screen");
        root.setAlignment(Pos.TOP_LEFT);
        loadStartingBalance(true);
        return root;
    }

    /** Reads the balance in the background; with suggest=true it also fills two amounts whose sum is too high. */
    private void loadStartingBalance(boolean suggest) {
        Task<Account> task = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return service.refresh(account.accountId());
            }
        };
        task.setOnSucceeded(event -> {
            startingBalance = task.getValue().balance();
            startLabel.setText("Starting balance: " + Money.format(startingBalance));
            if (suggest) {
                // Each withdrawal is 60% of the balance: one fits, both together do not.
                BigDecimal each = startingBalance.multiply(new BigDecimal("0.60")).setScale(2, RoundingMode.DOWN);
                if (each.signum() <= 0) {
                    each = new BigDecimal("10.00");
                }
                amountA.setText(each.toPlainString());
                amountB.setText(each.toPlainString());
            }
            runButton.setDisable(false);
        });
        task.setOnFailed(event -> startLabel.setText("Failed: " + Background.messageOf(task.getException())));
        Background.run(task);
    }

    private void runTest() {
        BigDecimal a;
        BigDecimal b;
        try {
            a = AtmService.parseAmount(amountA.getText());
            b = AtmService.parseAmount(amountB.getText());
        } catch (AtmException exception) {
            verdict.setText("Failed: " + exception.getMessage());
            return;
        }
        runButton.setDisable(true);
        finishedWorkers = 0;
        successfulTotal = BigDecimal.ZERO.setScale(2);
        log.clear();
        verdict.setText("Running...");

        // Read the balance just before the test, then start both workers behind one "gate".
        Task<Account> before = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return service.refresh(account.accountId());
            }
        };
        before.setOnSucceeded(event -> {
            startingBalance = before.getValue().balance();
            startLabel.setText("Starting balance: " + Money.format(startingBalance));
            write("Starting balance " + Money.format(startingBalance) + ". Requested A " + Money.format(a)
                    + " + B " + Money.format(b) + " = " + Money.format(a.add(b))
                    + (a.add(b).compareTo(startingBalance) > 0 ? " (more than the balance)" : ""));

            CountDownLatch gate = new CountDownLatch(1);
            Background.run(worker("A", a, gate));
            Background.run(worker("B", b, gate));
            write("Both worker threads are waiting at the gate. Opening the gate now.");
            gate.countDown();   // releases both threads at the same moment
        });
        before.setOnFailed(event -> {
            verdict.setText("Failed: " + Background.messageOf(before.getException()));
            runButton.setDisable(false);
        });
        Background.run(before);
    }

    private Task<WorkerResult> worker(String name, BigDecimal amount, CountDownLatch gate) {
        Task<WorkerResult> task = new Task<>() {
            @Override
            protected WorkerResult call() throws Exception {
                gate.await();
                String thread = Thread.currentThread().getName();
                long start = System.nanoTime();
                try {
                    BankTransaction done = service.withdraw(account.accountId(), amount);
                    return new WorkerResult(name, thread, amount, true,
                            "balance after: " + Money.format(done.balanceAfter()), seconds(start));
                } catch (AtmException exception) {
                    return new WorkerResult(name, thread, amount, false, exception.getMessage(), seconds(start));
                }
            }
        };
        task.setOnSucceeded(event -> workerFinished(task.getValue()));
        task.setOnFailed(event -> workerFinished(new WorkerResult(name, "?", amount, false,
                Background.messageOf(task.getException()), 0)));
        return task;
    }

    private void workerFinished(WorkerResult result) {
        write("Worker " + result.worker() + " (" + result.thread() + ") withdraw " + Money.format(result.amount())
                + ": " + (result.success() ? "SUCCESS, " : "REJECTED, ") + result.message()
                + String.format(" [%.2f s]", result.seconds()));
        if (result.success()) {
            successfulTotal = successfulTotal.add(result.amount());
        }
        finishedWorkers++;
        if (finishedWorkers == 2) {
            readFinalBalance();
        }
    }

    private void readFinalBalance() {
        Task<Account> after = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return service.refresh(account.accountId());
            }
        };
        after.setOnSucceeded(event -> {
            BigDecimal finalBalance = after.getValue().balance();
            BigDecimal expected = startingBalance.subtract(successfulTotal);
            write("Final balance " + Money.format(finalBalance) + " = starting " + Money.format(startingBalance)
                    + " - successful withdrawals " + Money.format(successfulTotal) + ".");
            boolean correct = finalBalance.signum() >= 0 && finalBalance.compareTo(expected) == 0;
            verdict.setText(correct ? "Result: correct. The balance never went below zero."
                    : "Result: WRONG. Check the transaction code.");
            startLabel.setText("Balance now: " + Money.format(finalBalance) + " (run again to test with this balance)");
            runButton.setDisable(false);
        });
        after.setOnFailed(event -> {
            verdict.setText("Failed: " + Background.messageOf(after.getException()));
            runButton.setDisable(false);
        });
        Background.run(after);
    }

    private void write(String line) {
        log.appendText("[" + LocalTime.now().format(LOG_TIME) + "] " + line + "\n");
    }

    private static double seconds(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000_000.0;
    }
}
