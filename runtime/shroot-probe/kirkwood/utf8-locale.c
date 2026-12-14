/* Locale adapter for the unmodified Linux ARM64 worker in the lab VM. */
extern char *setlocale(int category, const char *locale);

__attribute__((constructor))
static void use_utf8_locale(void) {
    (void)setlocale(6, "C.UTF-8");
}
