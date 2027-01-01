// License: GPL. For details, see LICENSE file.
package org.openstreetmap.josm.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openstreetmap.josm.command.ChangePropertyCommand;
import org.openstreetmap.josm.command.Command;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.testutils.annotations.BasicPreferences;

/**
 * Unit tests of {@link UndoRedoHandler} with commands on two data sets.
 */
@BasicPreferences
class UndoRedoHandlerTest {
    private final UndoRedoHandler handler = UndoRedoHandler.getInstance();
    private final Node a = nodeInNewDataSet();
    private final Node b = nodeInNewDataSet();

    private static Node nodeInNewDataSet() {
        Node node = new Node(LatLon.ZERO);
        new DataSet().addPrimitive(node);
        return node;
    }

    @BeforeEach
    @AfterEach
    void clean() {
        handler.clean();
    }

    private Command rename(Node node, String name) {
        Command command = new ChangePropertyCommand(node, "name", name);
        handler.add(command);
        return command;
    }

    /**
     * Undoing and redoing in one data set leaves newer commands on the other one alone.
     */
    @Test
    void testUndoAndRedoInOneDataSet() {
        Command a1 = rename(a, "1");
        Command a2 = rename(a, "2");
        Command b1 = rename(b, "1");

        handler.undo(a.getDataSet(), 1);
        assertEquals("1", a.get("name"));
        assertEquals("1", b.get("name"));
        assertEquals(List.of(a1, b1), handler.getUndoCommands());
        assertEquals(List.of(a2), handler.getRedoCommands());

        handler.undo(a.getDataSet(), 5);
        assertNull(a.get("name"));
        assertEquals(List.of(b1), handler.getUndoCommands());
        assertEquals(List.of(a1, a2), handler.getRedoCommands());

        handler.undo(b.getDataSet(), 1);
        handler.redo(a.getDataSet(), 5);
        assertEquals("2", a.get("name"));
        assertNull(b.get("name"));
        assertEquals(List.of(a1, a2), handler.getUndoCommands());
        assertEquals(List.of(b1), handler.getRedoCommands());
    }

    /**
     * Without a data set, undo and redo still follow the order of all commands.
     */
    @Test
    void testUndoAndRedoInAllDataSets() {
        Command a1 = rename(a, "1");
        Command b1 = rename(b, "1");
        handler.undo();
        assertEquals(List.of(a1), handler.getUndoCommands());
        handler.undo(5);
        assertEquals(List.of(a1, b1), handler.getRedoCommands());
        handler.redo();
        assertEquals("1", a.get("name"));
        assertNull(b.get("name"));
        handler.redo(5);
        assertEquals(List.of(a1, b1), handler.getUndoCommands());
    }

    /**
     * A new command only makes it impossible to redo what was undone in the same data set.
     */
    @Test
    void testAddKeepsRedoOfOtherDataSet() {
        rename(a, "1");
        Command b1 = rename(b, "1");
        handler.undo(2);
        Command a2 = rename(a, "2");
        assertEquals(List.of(a2), handler.getUndoCommands());
        assertEquals(List.of(b1), handler.getRedoCommands());
    }

    /**
     * Each data set has its own limit, so many edits in one don't use up the commands of another.
     */
    @Test
    void testLimitForEachDataSet() {
        Config.getPref().putInt("undo.max", 2);
        Command b1 = rename(b, "1");
        rename(a, "1");
        Command a2 = rename(a, "2");
        Command a3 = rename(a, "3");
        assertEquals(List.of(b1, a2, a3), handler.getUndoCommands());
    }

    /**
     * A command that can't be undone stays in its place.
     */
    @Test
    void testFailedUndo() {
        Command a1 = rename(a, "1");
        Command b1 = rename(b, "1");
        a.getDataSet().lock();
        assertThrows(InvocationTargetException.class, () -> SwingUtilities.invokeAndWait(() -> handler.undo(a.getDataSet(), 1)));
        assertEquals(List.of(a1, b1), handler.getUndoCommands());
        assertEquals(List.of(), handler.getRedoCommands());
    }
}
