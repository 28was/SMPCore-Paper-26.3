package dev.smpcore;

public enum Rank {
    DEFAULT("", "Member", false),
    MODERATOR("<aqua>[Mod]</aqua> ", "Moderator", true),
    ADMIN("<red>[Admin]</red> ", "Admin", true),
    OWNER("<dark_red><bold>[Owner]</bold></dark_red> ", "Owner", true);

    public final String prefix;
    public final String display;
    public final boolean staff;

    Rank(String prefix, String display, boolean staff) {
        this.prefix = prefix;
        this.display = display;
        this.staff = staff;
    }

    public boolean isStaff() { return staff; }
    public int level() { return ordinal(); }

    public static Rank parse(String s) {
        if (s == null) return null;
        for (Rank r : values()) if (r.name().equalsIgnoreCase(s)) return r;
        return null;
    }
}
