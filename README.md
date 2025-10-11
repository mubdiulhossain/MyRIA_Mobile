# mRIA – Mobile Retinal Image Analysis

mRIA is a standalone Android application for on-device retinal image analysis and diabetic retinopathy screening.  
It serves as the mobile deployment layer of a larger research framework, integrating multiple pre- and post-processing modules and an optimized deep-learning model for local inference.

> This repository contains the Android component only.  
> Model parameters, training, validation, and dataset processing are handled in a separate Python workspace [here].

---

## Purpose

Manual retinal analysis is time-consuming and requires significant expertise.  
mRIA provides a portable, AI-assisted interface that unifies:
- Retinal blood vessel (RBV) segmentation
- Optic disc (OD) localization and segmentation
- Diabetic retinopathy (DR) lesion detection (Hemorrhages, Hard Exudates, Microaneurysms, Soft Exudates)

The application offers a proof-of-concept for Computer-Assisted Diagnosis Systems (CADS) on mobile devices that can utilize handheld fundus lenses.

---

## Architecture Overview 

| Layer                 | Components                                                                           |
|-----------------------|--------------------------------------------------------------------------------------|
| UI                    | XML Views (Material Components)                                                      |
| Architecture Pattern  | MVVM + Repository + Service                                                          |
| State Management      | Combination of LiveData and StateFlow                                                |
| Background Operations | Android Service with internal state machine for inference and task control           |
| Camera / Image Input  | CameraX API for image capture and gallery import                                     |
| Processing Stack      | OpenCV Android for preprocessing and visualization                                   |
| Python Integration    | Chaquopy bridge for legacy retinal blood vessel (RBV) and optic disc (OD) processing |
| AI Inference          | TensorFlow Lite model for DR lesion segmentation                                     |
| Storage               | None (stateless runtime; results stored locally on demand)                           |

---

## Technical Specifications

| Parameter            | Value                                                                        |
|----------------------|------------------------------------------------------------------------------|
| minSdk               | 26                                                                           |
| targetSdk            | 35                                                                           |
| compileSdk           | 36                                                                           |
| Model Input          | 640×640 RGB, normalized [0–1], float32                                       |
| Model Output         | 640×640×6 probability maps → post-processed to 640×640×5 binary lesion masks |
| Frameworks           | Kotlin, OpenCV, TensorFlow Lite, Chaquopy (Python 3.8), AndroidX             |
| Hardware Requirement | ARMv8 / Android 8.0 (minimum)                                                |

---

## System Workflow

1. Image Acquisition – Capture with CameraX or select from gallery
2. Image Processing (Selectable):
   1. RBV – Retinal vessel segmentation using B-COSFIRE and Frangi filter. 
   2. OD – OD Localization based on hough circle transform and canny edge detection.
   3. DR – Diabetic Retinopathy lesion extraction with proposed Resnet50+UNet architecture.
3. AI Inference – On-device TFLite model processes DR lesions and OD segmentation
4. Display / Export – Color coded and rendered segmentation masks displayed in UI; optional save/share to local storage

---

## Development Status (Update WIP)

| Module                 | State              | Notes                                                   |
|------------------------|--------------------|---------------------------------------------------------|
| Core Inference         | Stable             | Fully functional with optimized TFLite model and python |
| UI Modernization       | In Progress (~50%) | Migrating to Material 3 theme and updated layouts       |
| Architecture Refactor  | Active             | MVVM + Repository + Service-state machine under testing |
| Service Class          | In Progress        | Issues running on background, not consistent            |
| Chaquopy Python Bridge | Maintained         | For RBV/OD processing                                   |
| Bug Fixes / QA         | Ongoing            | Stability tuning during UI transition                   |
---

## Setup & Build Instructions

1. Clone repository and open in Android Studio (Narwhal or later).
2. Place optimized models file in:
   - app/src/main/assets/fundus_classifier_int8.tflite
   - app/src/main/assets/res50UNet_loss_tflite.tflite
3. Sync Gradle and build.
4. Run on device (Minimum Android 8.0).
5. Ensure Chaquopy plugin is installed and python path is set in app level gradle file.

---

## Research Background

**Abstract (from associated thesis)**  
Diabetic Retinopathy (DR) is one of the leading causes of blindness among diabetic patients.  
This study introduces three distinctive retinal analysis methods with six feature extractions suitable for a unified CAD system:
1. Retinal Blood Vessel Segmentation – Filter-based approach using optimized B-COSFIRE and Frangi filters, validated on DRIVE, STARE, and HRF datasets.
2. Optic Disc Localization and Segmentation – Combines DL output with Hough-based circle detection (validated on MESSIDOR dataset).
3. DR Lesion Detection – Multi-class ResNet50 + UNet hybrid network trained on IDRiD dataset.  
   The Android GUI (mRIA) serves as the integration layer executing these methods in a unified mobile environment.

---

## Disclaimer

This application is for research and educational demonstration only.  
It is not a certified medical device and must not be used for clinical diagnosis or treatment.

---

## Related Resources
- Publications: [To be linked]
- Awards & Exhibitions: [To be linked]
- Research summary and model documentation: (internal workspace)

---

## Copyright

© 2023 Mubdiul Hossain & Dr. Aziah Ali.  
All rights reserved.  
This repository contains only the Android application layer of the mRIA system.

---

**Author:** [Mubdiul Hossain](mailto:mubdiul@outlook.com)  
**LinkedIn:** [https://www.linkedin.com/in/mubdiul/](https://www.linkedin.com/in/mubdiul/)  
**Repository:** Private – Development Version
