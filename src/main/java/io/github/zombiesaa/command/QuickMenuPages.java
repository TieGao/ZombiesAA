package io.github.zombiesaa.command;

/**
 * Pure-JDK paging model for the {@code /zgui} debug panel.
 *
 * <p>The panel is split into fixed category tabs. Each category owns one or
 * more consecutive content pages; the category page counts are derived from
 * the live catalog sizes passed to the constructor. The flattened page index
 * makes the bottom-left / bottom-right arrows a single previous/next
 * sequence across both within-category pages and category boundaries.</p>
 *
 * <p>This class intentionally has no Bukkit / Adventure types so the page
 * boundaries and navigation can be covered by the dependency-free
 * {@code QuickMenuSelfTest}.</p>
 */
public final class QuickMenuPages {
    /** Content slots on one page: 9 columns × 3 content rows. */
    public static final int PAGE_SIZE = 27;

    /** Tab order of the debug panel, left to right. */
    public enum Category {
        WEAPONS,
        PERKS,
        POWER_UPS,
        ARMOR,
        SKILLS,
        UTILITY
    }

    private final int[] itemCounts;
    private final int[] pagesPerCategory;
    private final int[] firstPages;
    private final int[] pageCategory;
    private final int totalPages;

    public QuickMenuPages(final int... itemCounts) {
        if (itemCounts == null || itemCounts.length != Category.values().length) {
            throw new IllegalArgumentException(
                    "Expected one item count for each of the " + Category.values().length + " categories");
        }
        this.itemCounts = itemCounts.clone();
        this.pagesPerCategory = new int[itemCounts.length];
        this.firstPages = new int[itemCounts.length];
        int total = 0;
        for (int i = 0; i < itemCounts.length; i++) {
            if (itemCounts[i] < 0) {
                throw new IllegalArgumentException("Negative item count at category index " + i);
            }
            firstPages[i] = total;
            // An empty category still keeps a visible tab/page with an empty grid.
            pagesPerCategory[i] = itemCounts[i] == 0 ? 1 : (itemCounts[i] + PAGE_SIZE - 1) / PAGE_SIZE;
            total += pagesPerCategory[i];
        }
        this.totalPages = total;
        this.pageCategory = new int[total];
        for (int category = 0; category < pagesPerCategory.length; category++) {
            final int pages = pagesPerCategory[category];
            for (int localPage = 0; localPage < pages; localPage++) {
                pageCategory[firstPages[category] + localPage] = category;
            }
        }
    }

    /** Number of flattened pages across all categories. */
    public int totalPages() {
        return totalPages;
    }

    /** Number of content items in a category. */
    public int itemCount(final Category category) {
        return itemCounts[requireCategory(category).ordinal()];
    }

    /** Number of pages a category needs (empty categories still get one page). */
    public int pagesInCategory(final Category category) {
        return pagesPerCategory[requireCategory(category).ordinal()];
    }

    /** First flattened page index of a category (the tab's jump target). */
    public int firstPage(final Category category) {
        return firstPages[requireCategory(category).ordinal()];
    }

    /** Category shown by a flattened page index. */
    public Category categoryAt(final int page) {
        return Category.values()[pageCategory[requirePage(page)]];
    }

    /** Zero-based page index inside the page's own category. */
    public int pageWithinCategory(final int page) {
        final int checked = requirePage(page);
        return checked - firstPages[pageCategory[checked]];
    }

    /** Zero-based item offset in the page's category's item list. */
    public int itemOffset(final int page) {
        return pageWithinCategory(page) * PAGE_SIZE;
    }

    /** Whether a previous flattened page exists. */
    public boolean hasPrevious(final int page) {
        return requirePage(page) > 0;
    }

    /** Whether a next flattened page exists. */
    public boolean hasNext(final int page) {
        return requirePage(page) + 1 < totalPages;
    }

    /** Previous page, clamped at the first page. */
    public int previous(final int page) {
        return Math.max(0, requirePage(page) - 1);
    }

    /** Next page, clamped at the last page. */
    public int next(final int page) {
        return Math.min(totalPages - 1, requirePage(page) + 1);
    }

    /** Clamp an arbitrary requested page index into the valid range. */
    public int clamp(final int page) {
        return Math.max(0, Math.min(totalPages - 1, page));
    }

    /** Flattened page index for a requested local page, clamping the local page. */
    public int pageFor(final Category category, final int localPage) {
        final Category checked = requireCategory(category);
        final int clamped = Math.max(0, Math.min(pagesInCategory(checked) - 1, localPage));
        return firstPages[checked.ordinal()] + clamped;
    }

    private static Category requireCategory(final Category category) {
        if (category == null) {
            throw new NullPointerException("category");
        }
        return category;
    }

    private int requirePage(final int page) {
        if (page < 0 || page >= totalPages) {
            throw new IllegalArgumentException("Page out of range: " + page + " (total=" + totalPages + ")");
        }
        return page;
    }
}
