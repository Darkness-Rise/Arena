import os

def process():
    for root, dirs, files in os.walk("/app/src/main/java/com/sindako/fararena"):
        for file in files:
            if file.endswith(".kt"):
                path = os.path.join(root, file)
                content = open(path, encoding="utf-8").read()
                new_content = content.replace("FFA_SKIRMISH", "FFA").replace("TEAM_DEATHMATCH", "TDM")
                if new_content != content:
                    open(path, "w", encoding="utf-8").write(new_content)
                    print(f"Updated {path}")

if __name__ == "__main__":
    process()
