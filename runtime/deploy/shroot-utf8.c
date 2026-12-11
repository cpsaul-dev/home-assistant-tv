/* libarchive converts PAX paths to the current glibc locale.
 * The helper starts in the C locale unless a caller initializes LC_CTYPE. */
extern char *setlocale(int, const char *);
extern long write(int, const void *, unsigned long);

__attribute__((constructor))
static void enable_utf8(void) {
    if (!setlocale(0, "C.UTF-8")) {
        static const char message[] = "Shroot compatibility: C.UTF-8 unavailable\n";
        write(2, message, sizeof(message) - 1);
    }
}
