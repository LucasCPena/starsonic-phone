// O SSCore (SSCore.h): o IPhoneApp para o Swift. Os textos passam em UTF-8 nos dois sentidos; o que não converte
// fica fora (initWithBytes:length:encoding: devolve nil). As chamadas que vêm das threads do núcleo (o post, o link e
// o cifrador) rodam cada uma no seu @autoreleasepool: essas threads não têm um.
#import "SSCore.h"

#include <memory>
#include <optional>
#include <string>
#include <utility>

#include "IPhoneApp.h"

namespace {

// O texto do nucleo como NSString; nil quando os bytes nao sao UTF-8.
NSString* ToNSString(const std::string& text) {
    return [[NSString alloc] initWithBytes:text.data() length:text.size() encoding:NSUTF8StringEncoding];
}

// O texto do Swift em UTF-8; nullopt quando nao converte (um surrogate sozinho, por exemplo).
std::optional<std::string> ToUtf8(NSString* text) {
    if (text == nil) return std::nullopt;
    NSData* data = [text dataUsingEncoding:NSUTF8StringEncoding];
    if (data == nil) return std::nullopt;
    if (data.length == 0) return std::string();
    return std::string(static_cast<const char*>(data.bytes), data.length);
}

// O cifrador do Swift (o KeychainCipher) como o SecretCipher do nucleo, com a referencia forte: ele dura o SSCore.
class CipherAdapter final : public starsonic::SecretCipher {
public:
    explicit CipherAdapter(id<SSCipher> cipher) : cipher_(cipher) {}

    std::optional<std::string> Protect(const std::string& utf8) override {
        @autoreleasepool {
            NSString* text = ToNSString(utf8);
            if (text == nil) return std::nullopt;
            return ToUtf8([cipher_ protect:text]);
        }
    }

    std::optional<std::string> Unprotect(const std::string& base64) override {
        @autoreleasepool {
            NSString* sealed = ToNSString(base64);
            if (sealed == nil) return std::nullopt;
            return ToUtf8([cipher_ unprotect:sealed]);
        }
    }

private:
    id<SSCipher> cipher_;
};

}  // namespace

@implementation SSCore {
    // Nesta ordem: o IPhoneApp morre antes do cifrador (o dealloc solta o app primeiro).
    std::unique_ptr<CipherAdapter> _cipher;
    std::unique_ptr<starsonic::IPhoneApp> _app;
    __weak id<SSCoreDelegate> _delegate;
    NSString* _diagnosticsPath;
}

- (nullable instancetype)initWithDataFolder:(NSString*)folder
                                    profile:(NSString*)profileText
                                    version:(NSString*)version
                                 deviceName:(NSString*)deviceName
                                  nullAudio:(BOOL)nullAudio
                                     cipher:(id<SSCipher>)cipher
                                   delegate:(id<SSCoreDelegate>)delegate
                                      error:(NSError**)error {
    self = [super init];
    if (self == nil) return nil;
    _delegate = delegate;
    _cipher = std::make_unique<CipherAdapter>(cipher);

    starsonic::IPhoneAppConfig config;
    config.dataFolder = ToUtf8(folder).value_or(std::string());
    config.profileText = ToUtf8(profileText).value_or(std::string());
    config.version = ToUtf8(version).value_or(std::string());
    config.deviceName = ToUtf8(deviceName).value_or(std::string());
    config.nullAudio = nullAudio;

    // O delegado fraco: o que chega depois de ele ir embora fica fora.
    __weak id<SSCoreDelegate> weakDelegate = delegate;
    starsonic::DesktopHooks hooks;
    hooks.post = [weakDelegate](const std::string& json) {
        @autoreleasepool {
            id<SSCoreDelegate> target = weakDelegate;
            NSString* text = ToNSString(json);
            if (target != nil && text != nil) [target coreDidPost:text];
        }
    };
    hooks.openUrl = [weakDelegate](const std::string& url) {
        @autoreleasepool {
            id<SSCoreDelegate> target = weakDelegate;
            NSString* text = ToNSString(url);
            if (target != nil && text != nil) [target coreOpenURL:text];
        }
    };

    std::string message;
    _app = starsonic::IPhoneApp::Create(std::move(config), std::move(hooks), *_cipher, &message);
    if (!_app) {
        if (error != nullptr) {
            NSString* text = ToNSString(message);
            *error = [NSError errorWithDomain:@"br.com.starsonic.phone.nucleo"
                                         code:1
                                     userInfo:@{NSLocalizedDescriptionKey : text ?: @"o nucleo nao abriu"}];
        }
        return nil;
    }
    _diagnosticsPath = ToNSString(_app->DiagnosticsPath()) ?: @"";
    return self;
}

- (void)start {
    if (_app) _app->Start();
}

- (void)handleCommand:(NSString*)json {
    const std::optional<std::string> text = ToUtf8(json);
    if (_app && text) _app->HandleCommand(*text);
}

- (void)setNetworkPathUsable:(BOOL)usable {
    if (_app) _app->SetNetworkPath(usable);
}

- (void)setInFront:(BOOL)inFront {
    if (_app) _app->SetInFront(inFront);
}

- (void)returnToForeground {
    if (_app) _app->ReturnToForeground();
}

- (void)log:(NSString*)line {
    const std::optional<std::string> text = ToUtf8(line);
    if (_app && text) _app->Log(*text);
}

- (void)shutdown {
    if (_app) _app->Shutdown();
}

- (NSString*)diagnosticsPath {
    return _diagnosticsPath;
}

- (void)dealloc {
    if (_app) {
        _app->Shutdown();
        _app.reset();
    }
}

@end
