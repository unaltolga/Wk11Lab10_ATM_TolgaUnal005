package ca.campusbank.atm.controller;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javafx.concurrent.Task;

/**
 * The worker threads of the ATM. Every database call runs here, never on the
 * JavaFX Application Thread, so the window keeps responding while MySQL works.
 *
 * A cached pool creates a new thread when all threads are busy, so two requests can
 * really run at the same time (needed for the concurrency test). The threads are daemon
 * threads: they do not keep the program alive after the window is closed.
 */
public final class Background {

    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static final ExecutorService WORKERS = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "atm-worker-" + COUNTER.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private Background() {
    }

    /** Starts the task on a worker thread. Its onSucceeded/onFailed handlers run on the JavaFX thread. */
    public static void run(Task<?> task) {
        WORKERS.submit(task);
    }

    public static void shutdown() {
        WORKERS.shutdownNow();
    }

    /** The message to show for a failed task. */
    public static String messageOf(Throwable error) {
        if (error == null) {
            return "Unknown error.";
        }
        if (error instanceof ca.campusbank.atm.service.AtmException) {
            return error.getMessage();
        }
        error.printStackTrace();
        return "Something went wrong. Please try again.";
    }
}
