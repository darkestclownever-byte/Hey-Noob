/* Batch runner: loads every level_XXX.json in a directory and runs both
 * hn_validate_level and hn_validate_no_shortcuts against it, reporting any
 * level that fails either check. Meant to run on a desktop toolchain, same
 * spirit as the existing "smoke-compiled on gcc" checks in VERIFICATION.md
 * -- no Android SDK/NDK needed. */
#include "hn_level.h"
#include "hn_validate.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dirent.h>

static char *read_file(const char *path, size_t *out_len) {
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    fseek(f, 0, SEEK_SET);
    char *buf = malloc((size_t)sz + 1);
    fread(buf, 1, (size_t)sz, f);
    buf[sz] = '\0';
    fclose(f);
    if (out_len) *out_len = (size_t)sz;
    return buf;
}

int main(int argc, char **argv) {
    if (argc < 2) {
        fprintf(stderr, "usage: %s <levels_dir>\n", argv[0]);
        return 1;
    }
    const char *dir_path = argv[1];
    DIR *dir = opendir(dir_path);
    if (!dir) { perror("opendir"); return 1; }

    int total = 0, unsolvable = 0, shortcut = 0, parse_fail = 0;
    struct dirent *ent;
    char path[1024];

    while ((ent = readdir(dir)) != NULL) {
        size_t nlen = strlen(ent->d_name);
        if (nlen < 6 || strcmp(ent->d_name + nlen - 5, ".json") != 0) continue;
        if (strcmp(ent->d_name, "index.json") == 0) continue;

        snprintf(path, sizeof(path), "%s/%s", dir_path, ent->d_name);
        size_t json_len = 0;
        char *json = read_file(path, &json_len);
        if (!json) continue;

        hn_level l = {0};
        hn_result r = hn_level_from_json(&l, json, json_len);
        free(json);
        if (r != HN_OK) {
            printf("PARSE_FAIL  %s\n", ent->d_name);
            parse_fail++;
            continue;
        }
        total++;

        hn_validate_report report;
        hn_validate_result base = hn_validate_level(&l, &report);
        if (base != HN_VALID_OK) {
            printf("UNSOLVABLE  %-20s reason=%s\n", ent->d_name, hn_validate_result_str(base));
            unsolvable++;
            continue;
        }

        hn_validate_result sc = hn_validate_no_shortcuts(&l, &report);
        if (sc == HN_VALID_SHORTCUT_FOUND) {
            printf("SHORTCUT    %-20s at tile (%d,%d) entity_kind=%d\n",
                   ent->d_name, report.shortcut_tx, report.shortcut_ty,
                   report.shortcut_entity_kind);
            shortcut++;
        }
    }
    closedir(dir);

    printf("\n--- Summary ---\n");
    printf("Levels checked:       %d\n", total);
    printf("Parse failures:       %d\n", parse_fail);
    printf("Unsolvable levels:    %d\n", unsolvable);
    printf("Levels with a found bypassable gate: %d\n", shortcut);
    return 0;
}
