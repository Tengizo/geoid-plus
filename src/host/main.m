// GeoID Plus launcher.
// Receives clicks, PDFs and geoeid-unitool:// links from macOS and passes them on:
//  - a website link always gets its own signing process, so an open main window never blocks it
//  - otherwise the running main window is brought forward, or started if there is none
#import <Cocoa/Cocoa.h>
#include <fcntl.h>
#include <signal.h>
#include <spawn.h>
#include <libproc.h>

extern char **environ;
static NSString *const kScheme = @"geoeid-unitool";

static NSString *resDir(void) { return NSBundle.mainBundle.resourcePath; }

static NSString *dataDir(void) {
    NSString *base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject;
    NSString *dir = [base stringByAppendingPathComponent:@"GeoID Plus"];
    [NSFileManager.defaultManager createDirectoryAtPath:[dir stringByAppendingPathComponent:@"inbox"]
                            withIntermediateDirectories:YES
                                             attributes:@{NSFilePosixPermissions: @0700} error:nil];
    return dir;
}

// The main window holds an fcntl lock for its whole life, so a crash can never leave a stale one.
static pid_t runningMain(void) {
    int fd = open([dataDir() stringByAppendingPathComponent:@"main.lock"].fileSystemRepresentation, O_RDWR);
    if (fd < 0) return 0;
    struct flock fl = {.l_type = F_WRLCK, .l_whence = SEEK_SET, .l_start = 0, .l_len = 0};
    int rc = fcntl(fd, F_GETLK, &fl);
    close(fd);
    if (rc != 0 || fl.l_type == F_UNLCK || fl.l_pid <= 0) return 0;
    char path[PROC_PIDPATHINFO_MAXSIZE] = {0};
    if (proc_pidpath(fl.l_pid, path, sizeof path) <= 0) return 0;
    return [@(path).lastPathComponent isEqualToString:@"java"] ? fl.l_pid : 0;
}

static BOOL spawnJava(NSArray<NSString *> *appArgs, BOOL web) {
    NSString *res = resDir(), *data = dataDir();
    NSString *java = [res stringByAppendingPathComponent:@"jre/bin/java"];
    NSMutableArray<NSString *> *a = [@[
        java,
        @"-Xdock:name=GeoID Plus",
        [@"-Xdock:icon=" stringByAppendingString:[res stringByAppendingPathComponent:@"AppIcon.icns"]],
        @"-XX:TieredStopAtLevel=1", @"-Xshare:auto", @"-Dfile.encoding=UTF-8",
        @"-Dsun.security.smartcardio.library=/System/Library/Frameworks/PCSC.framework/Versions/Current/PCSC",
        [@"-Dgeoid.res=" stringByAppendingString:res],
        [@"-Dgeoid.data=" stringByAppendingString:data],
        [@"-Dgeoid.host=" stringByAppendingString:NSBundle.mainBundle.executablePath],
        [@"-Dgeoid.log=" stringByAppendingString:web ? @"web.log" : @"app.log"],
        [@"-Dlog4j2.configurationFile=" stringByAppendingString:
            [NSURL fileURLWithPath:[res stringByAppendingPathComponent:@"log4j2.properties"]].absoluteString],
        @"-cp",
        [@[[res stringByAppendingPathComponent:@"container.jar"],
           [res stringByAppendingPathComponent:@"org.eclipse.osgi.jar"],
           [res stringByAppendingPathComponent:@"geoeid-unitool.jar"]] componentsJoinedByString:@":"],
        @"app.geoidplus.container.Main"] mutableCopy];
    [a addObjectsFromArray:appArgs];

    char **argv = calloc(a.count + 1, sizeof(char *));
    for (NSUInteger i = 0; i < a.count; i++) argv[i] = strdup(a[i].UTF8String);
    posix_spawnattr_t attr; posix_spawnattr_init(&attr);
    posix_spawnattr_setflags(&attr, POSIX_SPAWN_SETSID);
    posix_spawn_file_actions_t fa; posix_spawn_file_actions_init(&fa);
    posix_spawn_file_actions_addopen(&fa, 0, "/dev/null", O_RDONLY, 0);
    posix_spawn_file_actions_addopen(&fa, 1, "/dev/null", O_WRONLY, 0);
    posix_spawn_file_actions_addopen(&fa, 2, "/dev/null", O_WRONLY, 0);
    chdir(data.fileSystemRepresentation);
    pid_t pid = 0;
    return posix_spawn(&pid, java.fileSystemRepresentation, &fa, &attr, argv, environ) == 0;
}

static void openMain(NSString *pdf) {
    pid_t pid = runningMain();
    if (pid == 0) { spawnJava(pdf ? @[pdf] : @[], NO); return; }
    if (pdf) {
        NSString *inbox = [dataDir() stringByAppendingPathComponent:@"inbox"];
        NSString *name = [NSUUID.UUID.UUIDString stringByAppendingPathExtension:@"path"];
        [pdf writeToFile:[inbox stringByAppendingPathComponent:name] atomically:YES
                encoding:NSUTF8StringEncoding error:nil];
    }
    kill(pid, SIGINFO); // ignored by default, so harmless if the app is still starting
    [[NSRunningApplication runningApplicationWithProcessIdentifier:pid]
        activateWithOptions:NSApplicationActivateAllWindows];
}

@interface Launcher : NSObject <NSApplicationDelegate>
@property NSMutableArray<NSURL *> *pending;
@end

@implementation Launcher
- (void)application:(NSApplication *)app openURLs:(NSArray<NSURL *> *)urls { [self.pending addObjectsFromArray:urls]; }

- (void)applicationDidFinishLaunching:(NSNotification *)n {
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 150 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ [self route]; });
}

- (void)route {
    BOOL handled = NO;
    for (NSURL *u in self.pending) {
        if ([u.scheme.lowercaseString isEqualToString:kScheme]) { spawnJava(@[u.absoluteString], YES); handled = YES; }
        else if (u.isFileURL && [u.pathExtension.lowercaseString isEqualToString:@"pdf"]) { openMain(u.path); handled = YES; }
    }
    if (!handled) openMain(nil);
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 300 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ [NSApp terminate:nil]; });
}
@end

static NSURL *schemeURL(void) { return [NSURL URLWithString:[kScheme stringByAppendingString:@"://x"]]; }

int main(int argc, const char **argv) {
    @autoreleasepool {
        if (argc > 1 && strcmp(argv[1], "--handler") == 0) {
            printf("%s\n", [NSWorkspace.sharedWorkspace URLForApplicationToOpenURL:schemeURL()].path.UTF8String ?: "");
            return 0;
        }
        if (argc > 1 && strcmp(argv[1], "--become-handler") == 0) {
            __block int rc = 2;
            [NSWorkspace.sharedWorkspace setDefaultApplicationAtURL:NSBundle.mainBundle.bundleURL
                                               toOpenURLsWithScheme:kScheme
                                                  completionHandler:^(NSError *e) {
                rc = e ? 1 : 0;
                CFRunLoopStop(CFRunLoopGetMain());
            }];
            CFRunLoopRunInMode(kCFRunLoopDefaultMode, 60, false);
            return rc;
        }
        Launcher *d = [Launcher new];
        d.pending = [NSMutableArray array];
        NSApplication.sharedApplication.delegate = d;
        [NSApp run];
    }
    return 0;
}
