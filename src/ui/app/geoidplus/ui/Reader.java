package app.geoidplus.ui;

import ge.id.card.driver.api.Cards;
import java.util.List;

/** Reader polling control. PSDA's driver has it, but not in its public interface, hence the reflection. */
final class Reader {

    private final Object manager;

    Reader(Cards cards) {
        Object m = null;
        try {
            m = cards.getClass().getMethod("getManager").invoke(cards);
        } catch (ReflectiveOperationException e) {
            // reader state is then simply not shown
        }
        manager = m;
    }

    boolean connected() {
        Object terminals = call("getTerminals");
        return !(terminals instanceof List) || !((List<?>) terminals).isEmpty();
    }

    void pause() {
        call("stopPolling");
    }

    void resume() {
        call("startPolling");
    }

    private Object call(String method) {
        if (manager == null) {
            return null;
        }
        try {
            return manager.getClass().getMethod(method).invoke(manager);
        } catch (ReflectiveOperationException e) {
            org.slf4j.LoggerFactory.getLogger(Reader.class).warn("Reader call {} failed", method, e);
            return null;
        }
    }
}
