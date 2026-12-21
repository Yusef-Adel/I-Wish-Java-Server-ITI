package iti.iwish.server.features.serverconsole;

import java.net.BindException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** Desktop entry point for an operator who runs the server on this machine. */
public final class ServerConsoleApp {
    private ServerConsoleApp() {}

    public static void main(String[] args) {
        Application.launch(Window.class, args);
    }

    public static final class Window extends Application {
        private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
        private static final int ACTIVITY_LIMIT = 40;

        private final ServerConsoleRuntime runtime = new ServerConsoleRuntime();
        private final ExecutorService operations = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().name("iwish-console-operations").factory());
        private final Deque<String> activityLines = new ArrayDeque<>();
        private TextField host;
        private TextField port;
        private Button startButton;
        private Button stopButton;
        private Button refreshButton;
        private Label message;
        private Label listenerStatus;
        private Label httpStatus;
        private Label databaseStatus;
        private TextArea activity;
        private boolean running;
        private boolean closing;

        @Override
        public void start(Stage stage) {
            Label title = new Label("i-Wish Server");
            title.getStyleClass().add("console-title");
            Label subtitle = new Label("Start the server and check its connection to MySQL.");
            subtitle.getStyleClass().add("muted");

            host = new TextField(setting("iwish.http.host", "IWISH_HTTP_HOST", "127.0.0.1"));
            host.setId("bindAddress");
            port = new TextField(setting("iwish.http.port", "IWISH_HTTP_PORT", "9000"));
            port.setId("bindPort");
            host.setPrefColumnCount(20);
            port.setPrefColumnCount(6);
            GridPane config = new GridPane();
            config.setHgap(12);
            config.setVgap(6);
            config.add(labelFor("Bind address", host), 0, 0);
            config.add(labelFor("Port", port), 1, 0);
            config.add(host, 0, 1);
            config.add(port, 1, 1);
            GridPane.setHgrow(host, Priority.ALWAYS);

            startButton = button("Start server", "startServer", this::startServer);
            startButton.getStyleClass().add("primary");
            stopButton = button("Stop server", "stopServer", this::stopServer);
            refreshButton = button("Refresh status", "refreshStatus", this::refreshStatus);
            HBox actions = new HBox(10, startButton, stopButton, refreshButton);
            actions.setAlignment(Pos.CENTER_LEFT);

            message = new Label();
            message.setId("consoleMessage");
            message.setWrapText(true);
            message.getStyleClass().add("message");
            message.visibleProperty().bind(message.textProperty().isNotEmpty());
            message.managedProperty().bind(message.visibleProperty());

            listenerStatus = new Label("Stopped");
            listenerStatus.setId("listenerStatus");
            httpStatus = new Label("Not checked");
            httpStatus.setId("httpStatus");
            databaseStatus = new Label("Not checked");
            databaseStatus.setId("databaseStatus");
            GridPane statuses = new GridPane();
            statuses.setHgap(32);
            statuses.setVgap(11);
            statusRow(statuses, 0, "Listener", listenerStatus);
            statusRow(statuses, 1, "HTTP", httpStatus);
            statusRow(statuses, 2, "MySQL", databaseStatus);

            Label activityTitle = new Label("Recent activity");
            activityTitle.getStyleClass().add("section-title");
            activity = new TextArea();
            activity.setId("recentActivity");
            activity.setAccessibleText("Recent activity");
            activity.setEditable(false);
            activity.setWrapText(true);
            activity.setPrefRowCount(4);

            VBox console = new VBox(16, config, actions, message, new Separator(),
                    statuses, new Separator(), activityTitle, activity);
            console.getStyleClass().add("console");
            VBox page = new VBox(12, title, subtitle, console);
            page.setPadding(new Insets(28));
            ScrollPane viewport = new ScrollPane(page);
            viewport.setFitToWidth(true);
            viewport.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            Scene scene = new Scene(viewport, 730, 600);
            scene.getStylesheets().add(Objects.requireNonNull(
                    getClass().getResource("server-console.css")).toExternalForm());
            stage.setTitle("i-Wish Server");
            stage.setMinWidth(565);
            stage.setMinHeight(470);
            stage.setScene(scene);
            updateControls(false);
            record("Console opened. Server stopped.");
            stage.show();
        }

        private void startServer() {
            String address = host.getText().strip();
            if (address.isEmpty()) {
                feedback("Enter a bind address.", true);
                host.requestFocus();
                return;
            }

            int number;
            try {
                number = Integer.parseInt(port.getText().strip());
            } catch (NumberFormatException invalid) {
                number = 0;
            }
            if (number < 1 || number > 65535) {
                feedback("Enter a port between 1 and 65535.", true);
                port.requestFocus();
                return;
            }

            int requestedPort = number;
            feedback("Starting server…", false);
            run(() -> runtime.start(address, requestedPort), binding -> {
                running = true;
                String activeAddress = binding.host() + "  /  " + binding.port();
                listenerStatus.setText("Running at " + activeAddress);
                record("Server started at " + activeAddress + ".");
                refreshStatus();
            }, failure -> {
                String explanation = failure instanceof BindException
                        ? "Couldn’t bind to this address and port. Check the address or choose another port."
                        : "Couldn’t start the server. Check the bind address and port.";
                feedback(explanation, true);
                record("Server start failed.");
            });
        }

        private void stopServer() {
            feedback("Stopping server…", false);
            run(() -> {
                runtime.stop();
                return null;
            }, ignored -> {
                running = false;
                updateControls(false);
                listenerStatus.setText("Stopped");
                httpStatus.setText("Not checked");
                databaseStatus.setText("Not checked");
                feedback("", false);
                record("Server stopped.");
            }, failure -> {
                feedback("Couldn’t stop the server. Try again.", true);
                record("Server stop failed.");
            });
        }

        private void refreshStatus() {
            httpStatus.setText("Checking…");
            databaseStatus.setText("Checking…");
            feedback("", false);
            run(runtime::check, status -> {
                httpStatus.setText(status.http());
                databaseStatus.setText(status.database());
                record("HTTP " + status.http().toLowerCase(java.util.Locale.ROOT)
                        + " · MySQL " + status.database().toLowerCase(java.util.Locale.ROOT) + ".");
            }, failure -> {
                httpStatus.setText("Check failed");
                databaseStatus.setText("Not checked");
                feedback("Couldn’t check server status. Select Refresh status to try again.", true);
                record("Status check failed.");
            });
        }

        private <T> void run(Callable<T> operation, Consumer<T> success, Consumer<Throwable> failure) {
            updateControls(true);
            Task<T> task = new Task<>() {
                @Override
                protected T call() throws Exception {
                    return operation.call();
                }
            };
            task.setOnSucceeded(event -> {
                if (closing) return;
                updateControls(false);
                success.accept(task.getValue());
            });
            task.setOnFailed(event -> {
                if (closing) return;
                updateControls(false);
                failure.accept(task.getException());
            });
            operations.execute(task);
        }

        private void updateControls(boolean busy) {
            host.setDisable(busy || running);
            port.setDisable(busy || running);
            startButton.setDisable(busy || running);
            stopButton.setDisable(busy || !running);
            refreshButton.setDisable(busy || !running);
        }

        private void feedback(String text, boolean error) {
            message.setText(text);
            message.getStyleClass().remove("error");
            if (error) message.getStyleClass().add("error");
        }

        private void record(String entry) {
            if (activityLines.size() == ACTIVITY_LIMIT) activityLines.removeFirst();
            activityLines.addLast(LocalTime.now().format(TIME) + "   " + entry);
            activity.setText(String.join("\n", activityLines));
            activity.positionCaret(activity.getLength());
        }

        private static Button button(String text, String id, Runnable action) {
            Button button = new Button(text);
            button.setId(id);
            button.setOnAction(event -> action.run());
            return button;
        }

        private static Label labelFor(String text, TextField field) {
            Label label = new Label(text);
            label.setLabelFor(field);
            label.getStyleClass().add("field-label");
            return label;
        }

        private static void statusRow(GridPane grid, int row, String name, Label value) {
            Label label = new Label(name);
            label.getStyleClass().add("muted");
            value.getStyleClass().add("status-value");
            value.setAccessibleRole(AccessibleRole.TEXT);
            value.setWrapText(true);
            value.setAccessibleText(name + ": " + value.getText());
            value.textProperty().addListener((observable, previous, next) ->
                    value.setAccessibleText(name + ": " + next));
            grid.add(label, 0, row);
            grid.add(value, 1, row);
        }

        private static String setting(String property, String variable, String fallback) {
            return System.getProperty(property, System.getenv().getOrDefault(variable, fallback));
        }

        @Override
        public void stop() {
            closing = true;
            operations.execute(runtime::close);
            operations.shutdown();
        }
    }
}
