package unlucky.utility.client.config;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;

/** Only complete, flushed files become visible to the loader. */
final class ConfigFiles {
	private static final int LIMIT = 10;
	private final Path history;

	ConfigFiles(Path directory) {
		history = directory.resolve("backups");
	}

	static void write(Path file, String json) throws IOException {
		Path directory = file.toAbsolutePath().getParent();
		Files.createDirectories(directory);
		Path temp = Files.createTempFile(directory, ".unlucky-", ".tmp");
		try {
			try (FileChannel out = FileChannel.open(temp, StandardOpenOption.WRITE)) {
				ByteBuffer data = StandardCharsets.UTF_8.encode(json);
				while (data.hasRemaining()) out.write(data);
				out.force(true);
			}
			Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	List<Path> list() throws IOException {
		if (!Files.isDirectory(history)) return List.of();
		try (var files = Files.list(history)) {
			return files.filter(p -> p.getFileName().toString().matches("config-[0-9]{13}\\.json"))
					.filter(Files::isRegularFile).sorted(Comparator.reverseOrder()).toList();
		}
	}

	void backup(String json) throws IOException {
		List<Path> existing = list();
		long id = System.currentTimeMillis();
		if (!existing.isEmpty()) {
			Path latest = existing.getFirst();
			if (Files.readString(latest).equals(json)) return;
			id = Math.max(id, Long.parseLong(latest.getFileName().toString().substring(7, 20)) + 1);
		}
		write(history.resolve("config-" + id + ".json"), json);
		for (int i = LIMIT - 1; i < existing.size(); i++) Files.deleteIfExists(existing.get(i));
	}
}
