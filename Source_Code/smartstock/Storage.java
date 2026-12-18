package smartstock;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

interface Storage extends AutoCloseable {
  Store load();

  void save(Store store);

  default void close() {}
}

final class FileStorage implements Storage {
  private final Path file;
  private final FileChannel lockChannel;
  private final FileLock lock;

  FileStorage(Path file) {
    this.file = file.toAbsolutePath();
    FileChannel channel = null;
    FileLock obtained = null;
    try {
      Files.createDirectories(this.file.getParent());
      channel =
          FileChannel.open(
              this.file.resolveSibling(this.file.getFileName() + ".lock"),
              StandardOpenOption.CREATE,
              StandardOpenOption.WRITE);
      obtained = channel.tryLock();
      if (obtained == null) throw new IOException("Already open");
    } catch (Exception e) {
      if (channel != null)
        try {
          channel.close();
        } catch (IOException ignored) {
        }
      throw new BusinessException(
          "The workspace cannot be opened. Close other SmartStock windows and check folder"
              + " permissions.");
    }
    lockChannel = channel;
    lock = obtained;
  }

  public Store load() {
    if (!Files.exists(file)) return new Store();
    try (ObjectInputStream in = new ObjectInputStream(Files.newInputStream(file))) {
      in.setObjectInputFilter(
          info -> {
            if (info.depth() > 40
                || info.references() > 2_000_000
                || info.arrayLength() > 2_000_000) return ObjectInputFilter.Status.REJECTED;
            Class<?> c = info.serialClass();
            if (c == null) return ObjectInputFilter.Status.UNDECIDED;
            while (c.isArray()) c = c.getComponentType();
            if (c.isPrimitive()) return ObjectInputFilter.Status.ALLOWED;
            String name = c.getName();
            return name.startsWith("smartstock.")
                    || name.startsWith("java.lang.")
                    || name.startsWith("java.util.")
                    || name.startsWith("java.time.")
                ? ObjectInputFilter.Status.ALLOWED
                : ObjectInputFilter.Status.REJECTED;
          });
      Object o = in.readObject();
      if (o instanceof Store s) return s;
      throw new IOException("Invalid data");
    } catch (IOException | ClassNotFoundException e) {
      throw new BusinessException(
          "The local data file could not be read. It has not been overwritten.");
    }
  }

  public void save(Store store) {
    Path temp = null;
    try {
      temp = Files.createTempFile(file.getParent(), "smartstock-", ".tmp");
      try (FileOutputStream stream = new FileOutputStream(temp.toFile());
          ObjectOutputStream out = new ObjectOutputStream(stream)) {
        out.writeObject(store);
        out.flush();
        stream.getFD().sync();
      }
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      throw new BusinessException(
          "Unable to save the workspace safely. No changes were committed.");
    } finally {
      if (temp != null)
        try {
          Files.deleteIfExists(temp);
        } catch (IOException ignored) {
        }
    }
  }

  public void close() {
    try {
      lock.release();
      lockChannel.close();
    } catch (IOException ignored) {
    }
  }
}

final class MemoryStorage implements Storage {
  private Store store = new Store();

  public Store load() {
    return store.copy();
  }

  public void save(Store s) {
    store = s.copy();
  }
}
