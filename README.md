# MindHand: High-Performance Offline HTR for Android

**MindHand** is a mobile-based handwritten text recognition (HTR) system designed to bridge the gap between traditional handwritten documents and modern digital documentation.  

Leveraging a **Transformer Encoder-Decoder architecture** and the **Android NDK**, the system provides real-time, privacy-focused transcription of cursive and block handwriting directly on-device.

---

## 🚀 Key Features

- **Offline Inference**  
  All AI processing is performed locally via the Android NDK for total user privacy and zero reliance on cloud latency.

- **Transformer-Based Model**  
  Uses a **ResNet18 CNN backbone** for robust feature extraction combined with a multi-layer Transformer for complex spatial dependencies.

- **Batch Processing**  
  Supports selecting and processing multiple pages of handwritten notes sequentially to generate a single document.

- **Intelligent Preprocessing**  
  Built-in pipeline for resizing, perspective correction, and binarization to optimize recognition accuracy.

- **Archive & Export**  
  Searchable local history of scans with multi-format export options (**PDF, TXT, JSON**).

---

## 🛠️ Technical Architecture

MindHand follows a **modular three-tier architecture** designed for scalability and low-latency performance:

### 1. Presentation Layer (Kotlin / Jetpack Compose)
- Handles responsive UI  
- Manages real-time image capture via **CameraX**

### 2. Native Logic Layer (C++ / JNI)
- Interfaces with **LibTorch**
- Executes manual **Greedy Search decoding** for text generation

### 3. Data Layer (PyTorch Lite)
- Runs optimized Transformer model
- Uses **PyTorch Mobile Lite Interpreter** for efficient on-device inference

---

## 📂 Project Structure

```plaintext
MindHand/
├── app/
│   ├── src/main/
│   │   ├── cpp/                # C++ Logic Layer (NDK/JNI)
│   │   ├── assets/             # PyTorch Lite models (.ptl) and vocab
│   │   └── java/com/mindhand/  # Kotlin Presentation Layer
├── build.gradle                # Project-wide dependencies
└── settings.gradle             # Project configuration
