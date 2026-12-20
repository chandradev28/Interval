"""Check the default launcher and all alternative icons in the merged manifest."""
import sys
from xml.etree import ElementTree

ANDROID = "{http://schemas.android.com/apk/res/android}"


def launchers(manifest):
    app = manifest.find("application")
    if app is None or app.get(ANDROID + "enabled", "true") != "true":
        raise ValueError("Missing or disabled application")
    activities = set()
    enabled = []
    for node in app:
        if node.tag not in ("activity", "activity-alias"):
            continue
        name = node.attrib[ANDROID + "name"]
        active = node.get(ANDROID + "enabled", "true") == "true"
        if node.tag == "activity" and active:
            activities.add(name)
        for intent in node.findall("intent-filter"):
            actions = {x.get(ANDROID + "name") for x in intent.findall("action")}
            categories = {x.get(ANDROID + "name") for x in intent.findall("category")}
            if "android.intent.action.MAIN" not in actions or "android.intent.category.LAUNCHER" not in categories:
                continue
            if node.get(ANDROID + "exported") != "true":
                raise ValueError(f"Launcher {name} must be exported")
            if node.tag == "activity-alias" and node.get(ANDROID + "targetActivity") not in activities:
                raise ValueError(f"Launcher {name} has no enabled target activity")
            if active:
                enabled.append(name)
            break
    if len(enabled) != 1:
        raise ValueError(f"Expected one enabled launcher, found {enabled}")
    return enabled[0]


if __name__ == "__main__":
    print("Default launcher:", launchers(ElementTree.parse(sys.argv[1]).getroot()))
