"""Crea le icone dei menu (tratto da 2 su griglia 24): python3 tools/icone.py"""
I = {
    "back": "M19,12H5M11,6L5,12L11,18", "close": "M6,6L18,18M18,6L6,18", "more": "M12,5V5.01M12,12V12.01M12,19V19.01",
    "undo": "M9,14L4,9L9,4M4,9H15A5,5 0 0 1 15,19H8", "redo": "M15,14L20,9L15,4M20,9H9A5,5 0 0 0 9,19H16",
    "delete": "M5,7H19M9,7V4H15V7M7,7L8,20H16L17,7M10.5,11V16M13.5,11V16",
    "camera": "M4,8H8L9.5,5H14.5L16,8H20V19H4ZM12,10A3.2,3.2 0 1 0 12,16.4A3.2,3.2 0 1 0 12,10",
    "gallery": "M4,5H20V19H4ZM4,16L9,11L13,15L15.5,12.5L20,17M15.5,8.5V8.51",
    "folder": "M3,6H9L11,8.5H21V19H3Z", "building": "M5,21V4H19V21M3,21H21M9,8H10M14,8H15M9,12H10M14,12H15M10,21V16.5H14V21",
    "theme": "M12,3A9,9 0 1 0 12,21A9,9 0 1 0 12,3M12,3V21M12,8H18M12,12H20.8M12,16H18",
    "help": "M12,3A9,9 0 1 0 12,21A9,9 0 1 0 12,3M9.5,9.5A2.5,2.5 0 1 1 12,12.2V13.5M12,17V17.01",
    "info": "M12,3A9,9 0 1 0 12,21A9,9 0 1 0 12,3M12,11V16.5M12,7.5V7.51",
    "mail": "M3,6H21V18H3ZM3,7L12,13.5L21,7", "globe": "M12,3A9,9 0 1 0 12,21A9,9 0 1 0 12,3M3,12H21M12,3C7.5,7.5 7.5,16.5 12,21C16.5,16.5 16.5,7.5 12,3",
    "code": "M8,7L3,12L8,17M16,7L21,12L16,17M13.5,5L10.5,19", "heart": "M12,20L4.5,12.5A4.6,4.6 0 0 1 12,7A4.6,4.6 0 0 1 19.5,12.5Z",
    "shield": "M12,3L19.5,6V11.5C19.5,16 16.5,19.5 12,21C7.5,19.5 4.5,16 4.5,11.5V6Z", "edit": "M4,20L5,15.5L16,4.5L19.5,8L8.5,19ZM13.5,7L17,10.5",
    "copy": "M9,9H20V20H9ZM15,9V4H4V15H9", "depth": "M4,4V20M9,12H20M15,7L20,12L15,17", "distance": "M12,8.5A3.5,3.5 0 1 0 12,1.5A3.5,3.5 0 1 0 12,8.5M12,8.5V14M3,19H21M5.5,16.5L2.5,21.5M21.5,16.5L18.5,21.5",
    "tag": "M4,4H12L20.5,12.5L12.5,20.5L4,12ZM8,8V8.01", "wand": "M4,20L14,10M17,2.5V7.5M14.5,5H19.5M20,12V15M18.5,13.5H21.5M8,3.5V6.5M6.5,5H9.5",
    "share": "M12,15V4M8,8L12,4L16,8M5,13V20H19V13", "save": "M12,4V15M8,11L12,15L16,11M5,16V20H19V16",
    "sheet": "M6,3H14L19,8V21H6ZM14,3V8H19M9,13H16M9,17H14", "drawing": "M4,20V4L20,20ZM8,16V13.5L10.5,16Z", "table": "M4,5H20V19H4ZM4,10H20M4,14.5H20M10,5V19",
    "computer": "M4,5H20V16H4ZM9,20H15M12,16V20", "flat": "M4,4H20V20H4ZM4,12H20M12,4V20", "check": "M5,12.5L10,17.5L19.5,7",
    "move": "M6,4L18.5,11L12.7,12.7L10.5,18.5Z", "rect": "M4,6H20V18H4Z", "poly": "M4,18L7,6L15,4L20,12L16,19Z", "line": "M4,15H20M7,11.5L2.5,18.5M21.5,11.5L17,18.5M7,7H17",
    "k_facade": "M4,20V6H20V20ZM2.5,6H21.5M8,10H9M12,10H13M16,10H17M8,14.5H9M12,14.5H13M16,14.5H17", "k_window": "M6,4H18V19H6ZM12,4V19M6,11H18M4,21.5H20",
    "k_door": "M6.5,21V3.5H17.5V21M3.5,21H20.5M14,12.5V12.51", "k_opening": "M5,21V11A7,7 0 0 1 19,11V21M2.5,21H21.5",
    "k_balcony": "M4,10.5H20M4,20H20M5,10.5V20M8.5,10.5V20M12,10.5V20M15.5,10.5V20M19,10.5V20M8,10.5V3H16V10.5", "k_detail": "M12,3.5L14.6,9L20.5,9.7L16.2,13.8L17.3,19.7L12,16.8L6.7,19.7L7.8,13.8L3.5,9.7L9.4,9Z",
}
T = """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
    <path android:strokeColor="#FF000000" android:strokeWidth="1.8" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="%s" />
</vector>
"""
if __name__ == "__main__":
    for n, d in I.items():
        open(f"app/src/main/res/drawable/ic_{n}.xml", "w").write(T % d)
