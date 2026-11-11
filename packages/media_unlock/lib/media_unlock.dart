/// 加密音乐解锁（纯 Dart，零依赖）。
///
/// 目录约定：
/// * `src/core/`  与格式无关的基元：AES、音频格式嗅探、统一结果类型
/// * `src/qmc/`   QQ 音乐 QMC：静态表、TEA、EKey、两种流密码、四种尾部容器
/// * `src/ncm/`   网易云 NCM
/// * `src/kgm/`   酷狗 KGM / VPR
/// * `src/xm/`    喜马拉雅 XM
/// * `src/unlocker.dart`  按文件头路由到上面四个家族
///
/// 应用侧只需要 `MediaUnlocker`；只想用某个格式时再直接 import 对应解密器。
library;

export 'src/core/aes.dart'
    show Aes, aesCbcDecrypt, aesCbcEncrypt, aesEcbDecrypt, aesEcbEncrypt, pkcs7Pad, pkcs7Unpad;
export 'src/core/audio_type.dart'
    show
        NeedMoreHeader,
        detectAudioExtension,
        detectAudioType,
        headerMetadataSize,
        looksLikeAudio;
export 'src/core/result.dart' show UnlockFormat, UnlockResult;

export 'src/kgm/kgm_decryptor.dart' show KgmResult, decryptKgm, looksLikeKgm;
export 'src/ncm/ncm_decryptor.dart'
    show NcmResult, decryptNcm, looksLikeNcm, ncmCoreKey, ncmKeyStream;
export 'src/qmc/cipher.dart'
    show MapCipher, QmcCipher, Rc4Cipher, getSegmentKey, keyCompress, makeCipher, qmc1Transform, qmc2Hash;
export 'src/qmc/constants.dart'
    show
        defaultExtMap,
        ekeyV2Key1,
        ekeyV2Key2,
        ekeyV2Prefix,
        mapKeyMaxLen,
        supportedExtensions,
        v1KeySize,
        v1StaticKey;
export 'src/qmc/ekey.dart' show ekeyDecrypt, ekeySimpleKey;
export 'src/qmc/footer.dart' show FooterInfo, FooterParseException, FooterType, parseFooter;
export 'src/qmc/keystream_recovery.dart'
    show KeystreamRecoveryResult, tryRecoverQmcKeystream;
export 'src/qmc/qmc_decryptor.dart'
    show DecryptResult, QmcDecryptor, QmcException, kErrNoEmbeddedKey, kErrNotQmc;
export 'src/qmc/tea.dart' show teaCbcDecrypt, teaDecryptBlock;
export 'src/unlocker.dart' show MediaUnlocker, allUnlockExtensions;
export 'src/xm/xm_decryptor.dart' show XmResult, decryptXm, looksLikeXm;
