// The one thing about HDR that Android only lets native code do: saying in which colours the pictures for a surface are.

#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>

// Since Android 9, and the app runs on 8 as well
typedef int32_t (*set_space)(ANativeWindow *, int32_t);
typedef int32_t (*get_space)(ANativeWindow *);

// Returns what it was before, or -1 if it can't be said
JNIEXPORT jint JNICALL Java_com_mira_player_player_Light_say(JNIEnv *env, jobject self, jobject surface, jint space) {
  static set_space set;
  static get_space get;
  (void) self;
  if (!set || !get) {
    void *library = dlopen("libnativewindow.so", RTLD_NOW);
    if (!library) return -1;
    set = (set_space) dlsym(library, "ANativeWindow_setBuffersDataSpace");
    get = (get_space) dlsym(library, "ANativeWindow_getBuffersDataSpace");
    if (!set || !get) return -1;
  }
  ANativeWindow *window = ANativeWindow_fromSurface(env, surface);
  if (!window) return -1;
  jint before = get(window);
  if (before != space && set(window, space) != 0) before = -1;
  ANativeWindow_release(window);
  return before;
}
