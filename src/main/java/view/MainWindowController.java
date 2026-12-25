package view;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.Optional;

import controller.PuzzleController;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.ListChangeListener;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;
import model.entity.Puzzle;
import repository.IRepository;

public class MainWindowController {

    @FXML
    private Label timerLabel;
    @FXML
    private MenuButton newGameBtn;
    @FXML
    private Button saveGameBtn;
    @FXML
    private Button loadGameBtn;
    @FXML
    private Button undoBtn;
    @FXML
    private Button redoBtn;
    @FXML
    private Button resetBtn;
    @FXML
    private Button showHintBtn;
    @FXML
    private Label availableHintsLabel;
    @FXML
    private Button checkSolutionBtn;
    @FXML
    private Button themesBtn;
    @FXML
    private Button aboutBtn;
    @FXML
    private Button exitBtn;
    @FXML
    private GridPane sudokuGrid;
    @FXML
    private HBox numberButtons;

    private PuzzleController puzzleController;
    private IRepository repository;
    private Timeline timer;
    private int secondsElapsed;
    private TextField lastFocused;
    private int valueBeforeEdit = 0;   // value of the focused cell before the player changes it
    private GridPanelView gridPanelView;

    private static final String LIGHT_THEME = "/start/light-theme.css";
    private static final String DARK_THEME = "/start/dark-theme.css";
    private boolean darkTheme = false;

    public MainWindowController() {}

    public void setRepository(IRepository repository) {
        this.repository = repository;
    }

    public void setPuzzleController(PuzzleController puzzleController) {
        this.puzzleController = puzzleController;
    }

    @FXML
    private void initialize() {
        setupEventHandlers();
        setupTimer();
        setupThemes();
    }

    private void setupEventHandlers() {
        newGameBtn.getItems().forEach(item -> item.setOnAction(e -> handleNewGame(item)));
        saveGameBtn.setOnAction(e -> handleSave());
        loadGameBtn.setOnAction(e -> handleLoad());
        undoBtn.setOnAction(e -> handleUndo());
        redoBtn.setOnAction(e -> handleRedo());
        resetBtn.setOnAction(e -> handleReset());
        showHintBtn.setOnAction(e -> handleShowHint());
        checkSolutionBtn.setOnAction(e -> handleCheckSolution());
        themesBtn.setOnAction(e -> handleThemes());
        aboutBtn.setOnAction(e -> handleAbout());
        exitBtn.setOnAction(e -> handleExit());
        numberButtons.getChildren().forEach(button -> button.setOnMouseClicked(this::handleButtonInput));
    }

    public void setupGrid() {
        gridPanelView = new GridPanelView(puzzleController.getPuzzle(), this);
        addFocusListenersToGrid();
        setupAvailableHintsListener();
    }

    private void addFocusListenersToGrid() {
        sudokuGrid.getChildren().forEach(node -> {
            if (node instanceof TextField textField) {
                textField.focusedProperty().addListener((obs, oldValue, newValue) -> {
                    if (newValue) {
                        lastFocused = textField;
                        refreshValueBeforeEdit();
                    }
                });
            }
        });
    }

    private void setupAvailableHintsListener() {
        puzzleController.getPuzzle().availableHintsProperty().addListener((obs, oldValue, newValue) -> {
            availableHintsLabel.setText("Available Hints: " + newValue);
            showHintBtn.setDisable(newValue.intValue() == 0);
        });
        availableHintsLabel.setText("Available Hints: " + puzzleController.getPuzzle().getAvailableHints());
    }

    private void setupTimer() {
        timer = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateTimer()));
        timer.setCycleCount(Timeline.INDEFINITE);
        startTimer();
    }

    private void updateTimer() {
        secondsElapsed++;
        int minutes = secondsElapsed / 60;
        int seconds = secondsElapsed % 60;
        timerLabel.setText(String.format("%02d:%02d", minutes, seconds));
    }

    public void startTimer() {
        secondsElapsed = 0;
        timer.play();
    }

    public void stopTimer() {
        timer.stop();
    }

    private void handleNewGame(MenuItem item) {
        String difficulty = item.getText();
        startNewGameWithDifficulty(difficulty);
        gridPanelView.setPuzzle(puzzleController.getPuzzle());
        enableGameButtons();
        setupAvailableHintsListener();
        startTimer();
    }

    private void startNewGameWithDifficulty(String difficulty) {
        switch (difficulty) {
            case "Novice":
                puzzleController.startNewGame(1);
                break;
            case "Easy":
                puzzleController.startNewGame(2);
                break;
            case "Medium":
                puzzleController.startNewGame(3);
                break;
            case "Hard":
                puzzleController.startNewGame(4);
                break;
            case "Very Hard":
                puzzleController.startNewGame(5);
                break;
        }
    }

    private void enableGameButtons() {
        undoBtn.setDisable(false);
        redoBtn.setDisable(false);
        resetBtn.setDisable(false);
        showHintBtn.setDisable(false);
    }

    // Returns true only if the game was really written to the file
    private boolean handleSave() {
        try {
            repository.load();
        } catch (IllegalArgumentException ignored) {
            // empty file: there are no older games to keep
        } catch (IllegalStateException e) {
            // saving now would overwrite the games that are still in the damaged file
            new Alert(Alert.AlertType.ERROR, e.getMessage()).showAndWait();
            return false;
        }
        Window window = saveGameBtn.getScene().getWindow();
        TextInputDialog dialog = new TextInputDialog();
        dialog.initOwner(window);
        dialog.setTitle("Save Game");
        dialog.setHeaderText("Enter the name of the saved game");
        dialog.setContentText("Name:");
        Optional<String> name = dialog.showAndWait();
        if (name.isEmpty()) {
            return false;
        }
        puzzleController.updatePuzzle(name.get());
        repository.addPuzzleState(puzzleController.getPuzzle());
        try {
            repository.save();
        } catch (UncheckedIOException e) {
            new Alert(Alert.AlertType.ERROR, e.getMessage()).showAndWait();
            return false;
        }
        return true;
    }

    private void handleLoad() {
        try {
            repository.load();
            Window window = loadGameBtn.getScene().getWindow();
            ChoiceDialog<Puzzle> dialog = new ChoiceDialog<>();
            dialog.initOwner(window);
            dialog.setTitle("Load Game");
            dialog.setHeaderText("Select a saved game to load");
            dialog.setContentText("Saved Games:");
            dialog.getItems().addAll(repository.getPuzzleStates());
            dialog.showAndWait().ifPresent(puzzle -> {
                puzzleController.setPuzzle(puzzle);
                gridPanelView.setPuzzle(puzzle);
                setupGrid();
            });
        } catch (IllegalArgumentException | IllegalStateException e) {
            new Alert(Alert.AlertType.ERROR, e.getMessage()).showAndWait();
        }
    }

    private void handleUndo() {
        try {
            puzzleController.undo();
            refreshValueBeforeEdit();
        } catch (Exception e) {
            new Alert(Alert.AlertType.ERROR, e.getMessage()).showAndWait();
        }
    }

    private void handleRedo() {
        try {
            puzzleController.redo();
            refreshValueBeforeEdit();
        } catch (Exception e) {
            new Alert(Alert.AlertType.ERROR, e.getMessage()).showAndWait();
        }
    }

    private void handleReset() {
        puzzleController.reset();
    }

    private void handleShowHint() {
        puzzleController.giveHint();
        availableHintsLabel.setText("Available Hints: " + puzzleController.getPuzzle().getAvailableHints());
    }

    private void handleCheckSolution() {
        gridPanelView.showSolution();
        disableGameButtons();
        stopTimer();
    }

    private void disableGameButtons() {
        undoBtn.setDisable(true);
        redoBtn.setDisable(true);
        resetBtn.setDisable(true);
        showHintBtn.setDisable(true);
    }

    private void setupThemes() {
        updateThemesButtonText();
        // Theme every window when it opens: the main window and dialogs (save, load, about, exit).
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                change.getAddedSubList().forEach(this::applyTheme);
            }
        });
    }

    private void handleThemes() {
        darkTheme = !darkTheme;
        Window.getWindows().forEach(this::applyTheme);
        updateThemesButtonText();
    }

    private void applyTheme(Window window) {
        Scene scene = window.getScene();
        if (!(window instanceof Stage) || scene == null) {
            return; // popups such as the New Game menu take their style from their owner window
        }
        String light = stylesheet(LIGHT_THEME);
        String dark = stylesheet(DARK_THEME);
        scene.getStylesheets().removeAll(light, dark);
        String chosen = darkTheme ? dark : light;
        if (chosen != null) {
            scene.getStylesheets().add(chosen);
        }
    }

    private String stylesheet(String path) {
        URL url = getClass().getResource(path);
        return url == null ? null : url.toExternalForm();
    }

    private void updateThemesButtonText() {
        themesBtn.setText(darkTheme ? "Light theme" : "Dark theme");
    }

    private void handleAbout() {
        Window window = aboutBtn.getScene().getWindow();
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(window);
        alert.setTitle("About");
        alert.setHeaderText("Sudoku Game");
        alert.setContentText(readAboutFile());
        alert.resizableProperty().setValue(true);
        alert.getDialogPane().setPrefWidth(700);
        alert.getDialogPane().setPrefHeight(600);
        alert.showAndWait();
    }

    private String readAboutFile() {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader("about.txt"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
        } catch (FileNotFoundException e) {
            return "The about.txt file could not be found";
        } catch (IOException e) {
            return "An error occurred while reading the about.txt file";
        }
        return sb.toString();
    }

    private void handleExit() {
        Window window = exitBtn.getScene().getWindow();
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(window);
        alert.setTitle("Exit");
        alert.setHeaderText("Are you sure you want to exit? Any unsaved progress will be lost.");
        alert.setContentText("Choose your option:");
        alert.getButtonTypes().setAll(
                new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE),
                new ButtonType("Save"),
                new ButtonType("Exit")
        );
        alert.showAndWait().ifPresent(buttonType -> {
            if (buttonType.getText().equals("Save")) {
                if (handleSave()) {
                    System.exit(0);
                }
            } else if (buttonType.getText().equals("Exit")) {
                System.exit(0);
            }
        });
    }

        private void handleButtonInput(Event event) {
        Button source = (Button) event.getSource();
        if (lastFocused == null || !lastFocused.isEditable()) {
            return;
        }
        int row = GridPane.getRowIndex(lastFocused);
        int col = GridPane.getColumnIndex(lastFocused);
        lastFocused.requestFocus();   // focus first, so valueBeforeEdit holds the OLD value
        int newValue = source.getText().equals("X") ? 0 : Integer.parseInt(source.getText());
        if (newValue == 0) {
            lastFocused.clear();
        } else {
            lastFocused.setText(String.valueOf(newValue));
        }
        recordChange(row, col, newValue);
    }

    public void handleArrowKeys(KeyEvent event) {
        TextField source = (TextField) event.getSource();
        int row = GridPane.getRowIndex(source);
        int col = GridPane.getColumnIndex(source);
        switch (event.getCode()) {
            case UP -> moveFocus(row - 1, col);
            case DOWN -> moveFocus(row + 1, col);
            case LEFT -> moveFocus(row, col - 1);
            case RIGHT -> moveFocus(row, col + 1);
            default -> {}
        }
    }

    private void moveFocus(int row, int col) {
        if (row >= 0 && row < 9 && col >= 0 && col < 9) {
            sudokuGrid.getChildren().get(row * 9 + col + 1).requestFocus();
        }
    }

        public void handleCellInput(Event event) {
        TextField source = (TextField) event.getSource();
        source.requestFocus();
        if (!source.isEditable()) {
            return;
        }
        int row = GridPane.getRowIndex(source);
        int col = GridPane.getColumnIndex(source);
        String text = source.getText();
        int newValue = text.matches("[1-9]") ? Integer.parseInt(text) : 0;
        if (newValue == 0) {
            source.clear();
        }
        recordChange(row, col, newValue);
    }

    // Records one undoable change, only if the value really changed (arrow keys change nothing)
    private void recordChange(int row, int col, int newValue) {
        if (newValue == valueBeforeEdit) {
            return;
        }
        puzzleController.addCell(row, col, valueBeforeEdit, newValue);
        valueBeforeEdit = newValue;
    }

    // Reads the focused cell's current value from the model
    private void refreshValueBeforeEdit() {
        if (lastFocused != null) {
            valueBeforeEdit = puzzleController.getCell(GridPane.getRowIndex(lastFocused), GridPane.getColumnIndex(lastFocused));
        }
    }

    public GridPane getSudokuGrid() {
        return sudokuGrid;
    }
}