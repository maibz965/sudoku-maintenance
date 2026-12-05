package controller.undoredo;

import controller.PuzzleController;

public class CompleteCellAction implements IAction {
    private final int row;
    private final int col;
    private final int oldValue;   // value BEFORE the change (saved when the action is created)
    private final int value;      // value AFTER the change
    private final PuzzleController puzzleController;

    public CompleteCellAction(int row, int col, int oldValue, int value, PuzzleController sc) {
        this.row = row;
        this.col = col;
        this.oldValue = oldValue;
        this.value = value;
        this.puzzleController = sc;
    }

    @Override
    public void execute() {
        puzzleController.undoAddCell(row, col, value);
    }

    @Override
    public void undo() {
        puzzleController.undoAddCell(row, col, oldValue);
    }
}