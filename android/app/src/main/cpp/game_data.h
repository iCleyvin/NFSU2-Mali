#pragma once
#include <cstdio>
#include <dirent.h>
#include <sys/stat.h>
#include <string>
#include <stdexcept>
#include <android/log.h>

// The folder the app prepared from the player's copy (GameFiles.java): set by GameActivity before the
// game starts. The default is the original port's shared folder.
inline std::string gameRoot = "/storage/emulated/0/nfsu2";
inline void checkGameData() {
    const std::string root(gameRoot);
    FILE* exe = std::fopen((root + "/SPEED2.EXE").c_str(), "rb");
    if (!exe) throw std::runtime_error("Cannot read " + root + "/SPEED2.EXE; prepare the game again from the launcher");
    unsigned char magic[2]{};
    const size_t read = std::fread(magic, 1, 2, exe);
    std::fclose(exe);
    struct stat info{};
    if (read != 2 || magic[0] != 'M' || magic[1] != 'Z' ||
        stat((root + "/SPEED2.EXE").c_str(), &info) || info.st_size != 4800512)
        throw std::runtime_error("SPEED2.EXE does not match expected image size/header");
    for (const char* name : {"CARS", "CREDITS", "FRONTEND", "GLOBAL", "LANGUAGES", "MOVIES",
                             "NIS", "SDATA", "SOUND", "SUBTITLES", "TRACKS"}) {
        const auto path = root + "/" + name;
        DIR* dir = opendir(path.c_str());
        if (!dir) throw std::runtime_error("Cannot read game directory: " + path);
        unsigned files = 0;
        while (auto* entry = readdir(dir)) if (entry->d_name[0] != '.') ++files;
        closedir(dir);
        if (!files) throw std::runtime_error("Empty game directory: " + path);
        __android_log_print(ANDROID_LOG_INFO, "NFSU2", "Data directory %s: %u entries", name, files);
    }
    __android_log_print(ANDROID_LOG_INFO, "NFSU2", "Game data readable at %s; executable header/size OK (guest not running)", gameRoot.c_str());
}
