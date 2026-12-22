package com.gathin.tvhome;

/**
 * Single semantic token source for the global Frosted Silver Glass system.
 * Structural fallbacks remain opaque; translucent wallpaper glass is a separate presentation layer.
 */
final class TvUiTokens {
    // Cool silver structural surfaces and opaque fallbacks.
    static final int SHELL = 0xFF2C333B;
    static final int SURFACE = 0xFF35404A;
    static final int SURFACE_FOCUSED = 0xFF3F4B56;
    static final int SURFACE_SELECTED = 0xFF4C5C68;
    static final int SURFACE_IDLE = 0xFF2D3741;
    static final int INPUT_SURFACE = 0xFF333E48;
    static final int POPUP_SURFACE = 0xFF303A44;
    static final int DOCK_SURFACE = 0xFF242E38;
    static final int BORDER = 0xFF9EABB8;
    static final int DISABLED_SURFACE = 0x223F4A55;
    static final int DISABLED_BORDER = 0x559EABB8;
    static final int DISABLED_TEXT = 0x668B98A5;

    // Typography and accents.
    static final int TEXT_PRIMARY = 0xFFFFFFFF;
    static final int TEXT_SECONDARY = 0xFFE2E8EE;
    static final int ACCENT_SECTION = 0xFFD6E0E8;
    static final int ACCENT_BLUE = 0xFF4CA9C4;
    static final int ACCENT_CYAN = 0xFF00E5FF;
    // Warm Islamic accent is intentionally independent from the global silver/cyan theme.
    static final int ISLAMIC_GOLD = 0xFFFFC45A;
    static final int ISLAMIC_TEXT_SHADOW = 0xCC000000;
    static final int FOCUS_BORDER = 0xFFDCE5ED; // polished silver edge; cyan remains a restrained reflection
    static final int FOCUS_HALO = 0x35DCE5ED; // soft frosted-silver cursor veil
    static final int GLASS_VEIL_COLOR = 0x88343E48;

    // Persistent selected/active state is silver, never the same treatment as DPAD focus.
    static final int NAV_PROFILE_SELECTED = 0xFF46535F;
    static final int NAV_PROFILE_IDLE = 0xFF2B3540;
    static final int NAV_ITEM_SELECTED = 0xFF46535F;
    static final int NAV_ITEM_TEXT = 0xFFFFFFFF;
    static final int NAV_SELECTION_BORDER = 0x99DCE5ED;
    static final int NAV_ICON_TINT = TEXT_PRIMARY;

    static final int SUCCESS = 0xFF22C55E;
    static final int WARNING = 0xFFF59E0B;
    static final int DANGER = 0xFFEF4444;

    // TV typography scale (sp).
    static final float PAGE_TITLE_SP = 36f;
    static final float PAGE_HEADER_SP = 28f;
    static final float SECTION_TITLE_SP = 22f;
    static final float PRIMARY_VALUE_SP = 22f;
    static final float BODY_SP = 18f;
    static final float NAV_ITEM_TEXT_SP = 18f;
    static final float CARD_TITLE_SP = 18f;
    static final float CARD_SUBTITLE_SP = 16f;
    static final float SECTION_LABEL_SP = 14f;
    static final float METADATA_SP = 12f;

    // Geometry tokens remain unchanged; focus scale is deliberately neutral (no geometry change).
    static final float POPUP_RADIUS_DP = 24f;
    static final float CARD_RADIUS_DP = 18f;
    static final float ROW_RADIUS_DP = 14f;
    static final float NAV_ROW_RADIUS_DP = 14f;
    static final float NAV_ICON_RADIUS_DP = 10f;
    static final float NAV_ROW_HEIGHT_DP = 52f;
    static final float NAV_ROW_BOTTOM_MARGIN_DP = 4f;
    static final float NAV_FOCUS_SCALE = 1.0f;
    static final float CARD_FOCUS_SCALE = 1.0f;
    static final float FOCUS_STROKE_DP = 3f;
    static final int FOCUS_ANIMATION_MS = 120;
    static final int NAV_ROW_PADDING_HORIZONTAL_DP = 16;
    static final int NAV_ROW_PADDING_VERTICAL_DP = 8;
    static final int NAV_ICON_CONTAINER_DP = 32;
    static final int NAV_ICON_GLYPH_DP = 20;
    static final int NAV_ICON_MARGIN_END_DP = 12;
    static final int CARD_PADDING_HORIZONTAL_DP = 20;
    static final int CARD_PADDING_VERTICAL_DP = 14;
    static final int CARD_BOTTOM_MARGIN_DP = 10;
    static final int MIN_DPAD_TARGET_DP = 56;

    // The launcher's settings popup. It keeps the screen's own proportions, and every page is built on
    // one rhythm: capsules of one height, one gap between them.
    static final int SETTINGS_POPUP_WIDTH_DP = 840;
    static final int SETTINGS_POPUP_HEIGHT_DP = 472;
    static final int SETTINGS_POPUP_PADDING_DP = 18;
    static final int SETTINGS_SIDEBAR_WIDTH_DP = 204;
    static final int SETTINGS_COLUMN_GAP_DP = 18;
    static final int SETTINGS_HEADER_HEIGHT_DP = 40;
    static final int SETTINGS_FOOTER_HEIGHT_DP = 22;
    static final int SETTINGS_PANEL_SHADE = 0x66121A22; // the glass' deeper bottom, for long texts
    static final int SETTINGS_PANEL_SHADE_TOP = 0x2E22303C; // the glass' lighter top
    static final int SETTINGS_CURSOR = 0xFF5CC8FF; // the only blue in the popup: where the remote is
    static final int SETTINGS_SWITCH_OFF = 0xFF8B98A5;
    static final int SETTINGS_SELECTED = 0x2EFFFFFF;
    static final float SETTINGS_PAGE_TITLE_SP = 22f;
    static final float SETTINGS_BRAND_SP = 18f;
    /** The name and the time in the settings header. */
    static final float SETTINGS_WORDMARK_SP = 19f;
    /** Small capitals over or under a larger line: the popup's place, the date. */
    static final float SETTINGS_EYEBROW_SP = 10.5f;
    static final float SETTINGS_ROW_TITLE_SP = 15f;
    static final float SETTINGS_VALUE_SP = 14f;
    static final float SETTINGS_SECTION_SP = 13f;
    static final float SETTINGS_ROW_SUMMARY_SP = 12.5f;
    static final float SETTINGS_HINT_SP = 12f;
    static final int SETTINGS_CONTROL_HEIGHT_DP = 40;
    static final int SETTINGS_NAV_ROW_HEIGHT_DP = 42;
    static final int SETTINGS_NAV_ROW_GAP_DP = 4;
    static final int SETTINGS_ROW_MIN_HEIGHT_DP = 56;
    /** Six rows beside the profile card, no scrolling: 42 tall, 6 apart. */
    static final int SETTINGS_FRONT_ROW_HEIGHT_DP = 42;
    static final int SETTINGS_FRONT_ROW_GAP_DP = 6;
    static final int SETTINGS_ROW_PADDING_HORIZONTAL_DP = 16;
    static final int SETTINGS_ROW_PADDING_VERTICAL_DP = 7;
    static final int SETTINGS_ROW_GAP_DP = 8;

    private TvUiTokens() { }
}
