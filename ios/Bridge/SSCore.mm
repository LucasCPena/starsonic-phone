// O SSCore (SSCore.h): o mínimo para compilar (vermelho), sem o núcleo.
#import "SSCore.h"

@implementation SSCore

- (nullable instancetype)initWithDataFolder:(NSString*)folder
                                    profile:(NSString*)profileText
                                    version:(NSString*)version
                                 deviceName:(NSString*)deviceName
                                  nullAudio:(BOOL)nullAudio
                                     cipher:(id<SSCipher>)cipher
                                   delegate:(id<SSCoreDelegate>)delegate
                                      error:(NSError**)error {
    self = [super init];
    if (error != nullptr) {
        *error = [NSError errorWithDomain:@"br.com.starsonic.phone.nucleo"
                                     code:1
                                 userInfo:@{NSLocalizedDescriptionKey : @"ainda sem o nucleo"}];
    }
    return nil;
}

- (void)start {
}

- (void)handleCommand:(NSString*)json {
}

- (void)setNetworkPathUsable:(BOOL)usable {
}

- (void)setInFront:(BOOL)inFront {
}

- (void)log:(NSString*)line {
}

- (void)shutdown {
}

- (NSString*)diagnosticsPath {
    return @"";
}

@end
