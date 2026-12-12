Put the MobileNet model here (shared by edge and cloud):

    python -m edgelens_core.download_model models

Files: mobilenet_v1_1.0_224_quant.tflite, labels_mobilenet_quant_v1_224.txt
(.tflite files are git-ignored). Without them the services run OpenCV-only.
