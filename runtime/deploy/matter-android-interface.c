/* Translate network interface indices reported by Android.
 * Build the reader for Bionic and the preload library for the Linux guest. */

#ifdef __ANDROID__
#include <net/if.h>
#include <stdio.h>

int main(void) {
    struct if_nameindex *entries = if_nameindex();
    if (!entries) return 1;
    for (struct if_nameindex *entry = entries; entry->if_index; ++entry) {
        printf("%u=%s\n", entry->if_index, entry->if_name);
    }
    if_freenameindex(entries);
    return 0;
}
#else
#include <stddef.h>

/* The guest provides glibc. Declare the small ABI surface directly so the
 * shared object can be built with the Android NDK without a Linux sysroot. */
extern char *getenv(const char *);
extern unsigned long strtoul(const char *, char **, int);
extern char *strchr(const char *, int);
extern size_t strlen(const char *);
extern int memcmp(const void *, const void *, size_t);
extern void *memcpy(void *, const void *, size_t);
extern void *dlsym(void *, const char *);

#define RTLD_NEXT ((void *)-1)
#define MAX_INTERFACE_NAME 15

static unsigned lookup_interface(const char *name, unsigned index, char *output) {
    const char *entry = getenv("HR_INTERFACE_MAP");
    const size_t query_length = name ? strlen(name) : 0;
    while (entry && *entry) {
        const char *newline = strchr(entry, '\n');
        const char *end = newline ? newline : entry + strlen(entry);
        char *separator;
        const unsigned long value = strtoul(entry, &separator, 10);
        if (value && value == (unsigned)value && separator < end && *separator == '=') {
            const char *label = separator + 1;
            const size_t length = (size_t)(end - label);
            if (length && length <= MAX_INTERFACE_NAME) {
                if (name && length == query_length && !memcmp(label, name, length)) return (unsigned)value;
                if (index && value == index) {
                    memcpy(output, label, length);
                    output[length] = '\0';
                    return index;
                }
            }
        }
        entry = newline ? newline + 1 : NULL;
    }
    return 0;
}

unsigned if_nametoindex(const char *name) {
    unsigned index = lookup_interface(name, 0, NULL);
    if (index) return index;
    unsigned (*native)(const char *) = dlsym(RTLD_NEXT, "if_nametoindex");
    return native(name);
}

char *if_indextoname(unsigned index, char *name) {
    if (lookup_interface(NULL, index, name)) return name;
    char *(*native)(unsigned, char *) = dlsym(RTLD_NEXT, "if_indextoname");
    return native(index, name);
}
#endif
