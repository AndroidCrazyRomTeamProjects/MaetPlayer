#include <jni.h>

#ifndef _MAET_JNI_H
#define _MAET_JNI_H

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT jintArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_getSpiDimensions(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath);

JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_getSpiInfo(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath);

JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpi(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath,
        jstring outPath);

JNIEXPORT jboolean JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_previewSpi(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath,
        jobject surface);

JNIEXPORT jobject JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiToBitmap(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath);

JNIEXPORT jobject JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiBytesToBitmap(
        JNIEnv *env,
        jobject thiz,
        jbyteArray spiBytes);

JNIEXPORT jobjectArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiFrames(
        JNIEnv *env,
        jobject thiz,
        jstring spiPath);

JNIEXPORT jobjectArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiBytesFrames(
        JNIEnv *env,
        jobject thiz,
        jbyteArray spiBytes);

JNIEXPORT jbyteArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_encodeBitmapToSpiBytes(
        JNIEnv *env,
        jobject thiz,
        jobject bitmap,
        jint qp,
        jboolean shortSqh,
        jboolean useSbac,
        jint complexity);

JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_encodeBitmapToSpi(
        JNIEnv *env,
        jobject thiz,
        jobject bitmap,
        jstring outPath,
        jint qp,
        jboolean shortSqh,
        jboolean useSbac,
        jint complexity);

#ifdef __cplusplus
}
#endif

#endif // _MAET_JNI_H
