package ca.campusbank.atm;

import ca.campusbank.atm.controller.Background;
import ca.campusbank.atm.controller.DashboardController;
import ca.campusbank.atm.controller.LoginController;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.service.AtmService;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Campus Bank ATM Banking Simulator (educational simulation, fictional accounts only).
 * Starts on the login screen; after a successful login it shows the dashboard.
 */
public class MainApp extends Application {

    private static final String STYLESHEET = "/ca/campusbank/atm/atm.css";

    private final AtmService service = new AtmService();
    private Stage stage;

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("Campus Bank ATM");
        stage.setMinWidth(760);
        stage.setMinHeight(560);
        showLogin();
        stage.show();
    }

    public void showLogin() {
        setRoot(new LoginController(this, service).createView(), 820, 600);
    }

    public void showDashboard(Account account) {
        setRoot(new DashboardController(this, service, account).createView(), 900, 700);
    }

    private void setRoot(Parent root, double width, double height) {
        // Keep the window size the user chose; the first scene uses the given size.
        Scene current = stage.getScene();
        Scene scene = current == null ? new Scene(root, width, height)
                : new Scene(root, Math.max(width, current.getWidth()), Math.max(height, current.getHeight()));
        var css = MainApp.class.getResource(STYLESHEET);
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        stage.setScene(scene);
    }

    /** Called when the window closes: stops the worker threads. */
    @Override
    public void stop() {
        Background.shutdown();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
