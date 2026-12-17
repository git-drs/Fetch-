package net.drs.fetch.query;

import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parses Fetch search queries supporting plain text, @mod, and #tag tokens.
 */
public final class QueryParser {
	private final List<String> textTokens;
	private final List<String> modTokens;
	private final List<String> tagTokens;

	private QueryParser(List<String> textTokens, List<String> modTokens, List<String> tagTokens) {
		this.textTokens = textTokens;
		this.modTokens = modTokens;
		this.tagTokens = tagTokens;
	}

	public static QueryParser parse(String rawQuery) {
		if (rawQuery == null || rawQuery.isBlank()) {
			return new QueryParser(List.of(), List.of(), List.of());
		}
		List<String> text = new ArrayList<>();
		List<String> mods = new ArrayList<>();
		List<String> tags = new ArrayList<>();

		for (String part : rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
			if (part.isEmpty()) {
				continue;
			}
			if (part.startsWith("@") && part.length() > 1) {
				mods.add(part.substring(1));
			} else if (part.startsWith("#") && part.length() > 1) {
				tags.add(part.substring(1));
			} else {
				text.add(part);
			}
		}
		return new QueryParser(List.copyOf(text), List.copyOf(mods), List.copyOf(tags));
	}

	public boolean isEmpty() {
		return textTokens.isEmpty() && modTokens.isEmpty() && tagTokens.isEmpty();
	}

	public boolean matches(Identifier id, String lowerName, Set<String> lowerTags) {
		if (isEmpty()) {
			return true;
		}
		String namespace = id.getNamespace().toLowerCase(Locale.ROOT);
		String fullId = id.toString().toLowerCase(Locale.ROOT);

		for (String mod : modTokens) {
			if (!namespace.contains(mod)) {
				return false;
			}
		}
		for (String tag : tagTokens) {
			boolean anyTag = false;
			for (String t : lowerTags) {
				if (t.contains(tag)) {
					anyTag = true;
					break;
				}
			}
			if (!anyTag) {
				return false;
			}
		}
		for (String text : textTokens) {
			if (!lowerName.contains(text) && !fullId.contains(text)) {
				return false;
			}
		}
		return true;
	}
}
