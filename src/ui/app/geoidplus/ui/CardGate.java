package app.geoidplus.ui;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Keeps the main window and a website signing process from using the card at the same moment. */
final class CardGate {

    private final FileChannel channel;
    private FileLock lock;
    private int holders;

    CardGate() throws IOException {
        channel = FileChannel.open(Path.of(System.getProperty("geoid.data"), "card.lock"),
            StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    synchronized boolean tryEnter() throws IOException {
        if (holders == 0) {
            lock = channel.tryLock();
            if (lock == null) {
                return false;
            }
        }
        holders++;
        return true;
    }

    void enter() throws IOException, InterruptedException {
        while (!tryEnter()) {
            Thread.sleep(200);
        }
    }

    synchronized void leave() {
        if (--holders == 0) {
            try {
                lock.release();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
