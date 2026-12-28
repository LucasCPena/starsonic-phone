// O núcleo do app do iPhone (starsonic/iphone/IPhoneApp.h) para o Swift (spec do iPhone, 6.1): Objective-C puro, que
// o Swift vê pelo cabeçalho de ponte (Starsonic/Starsonic-Bridging-Header.h). O SSCore.mm embrulha o IPhoneApp:
// - o cifrador do Swift (a chave no Keychain) vira o SecretCipher do núcleo, guardado com a referência forte;
// - o delegado fica fraco, e recebe o que o núcleo manda à página (o postMessage) e os links que ele abre, na thread
//   de comandos do núcleo (o CoreHost passa para a fila principal);
// - o texto que não é UTF-8 não passa, em nenhum dos dois sentidos.
#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// O cifrador das senhas do núcleo (o KeychainCipher).
@protocol SSCipher <NSObject>
- (nullable NSString *)protect:(NSString *)text;      // o base64, ou nil
- (nullable NSString *)unprotect:(NSString *)sealed;  // o texto, ou nil
@end

/// Quem recebe o que o núcleo manda (o CoreHost).
@protocol SSCoreDelegate <NSObject>
- (void)coreDidPost:(NSString *)json;   // na thread de comandos do nucleo
- (void)coreOpenURL:(NSString *)url;    // na thread de comandos do nucleo
@end

@interface SSCore : NSObject
/// O IPhoneApp::Create. A falha (o perfil que não lê) devolve nil, com o NSError do domínio
/// br.com.starsonic.phone.nucleo, código 1, e o texto do núcleo.
- (nullable instancetype)initWithDataFolder:(NSString *)folder profile:(NSString *)profileText
                                    version:(NSString *)version deviceName:(NSString *)deviceName
                                  nullAudio:(BOOL)nullAudio cipher:(id<SSCipher>)cipher
                                   delegate:(id<SSCoreDelegate>)delegate error:(NSError **)error
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;
+ (instancetype)new NS_UNAVAILABLE;

- (void)start;
- (void)handleCommand:(NSString *)json;
- (void)setNetworkPathUsable:(BOOL)usable;
- (void)setInFront:(BOOL)inFront;
/// A cena que volta para a frente depois de ter saído dela: sem ligação, os transportes do motor são refeitos.
- (void)returnToForeground;
- (void)log:(NSString *)line;
- (void)shutdown;
@property (nonatomic, readonly) NSString *diagnosticsPath;
@end

NS_ASSUME_NONNULL_END
