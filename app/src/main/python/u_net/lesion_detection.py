import numpy as np
import Tools.filters as filters
import cv2
"""
import tensorflow as tf
import segmentation_models as sm
from tensorflow.keras.utils import to_categorical
from tensorflow.keras.optimizers import Adam
from os.path import dirname, join
"""

class LesionDetection:

    def __init__(self, target_size, num_class):
        #self.weight_path = join(dirname(__file__), "weights/weights.h5")
        self.target_size = target_size
        self.num_class = num_class
        #self.model = None
        print("PYTHON_LESION_called")
        #self.configure_resunet()


    """
    def image_preprocess(self, fundus_image):
        
        fundus_image     = cv2.resize(fundus_image, self.target_size)
        fundus_image     = np.reshape(fundus_image, (1,) + fundus_image.shape)
        fundus_image     = (fundus_image/255.).astype(np.float32)
        preprocess_input = sm.get_preprocessing('resnet50')
        fundus_image     = preprocess_input(fundus_image)
        
        return fundus_image

    def prediction(self, fundus_image):
        
        prediction = self.model(fundus_image, training = False)        
        
        return self.post_processing(prediction)

    def configure_resunet(self):
        print(tf.__version__)
        # define model
        pretrained_model = sm.Unet('resnet50',
                                   encoder_weights=None,
                                   input_shape=(self.target_size[0], self.target_size[1], 3),
                                   classes=self.num_class,
                                   activation='softmax',
                                   decoder_filters=(1024, 512, 256, 128, 64))

        pretrained_model.load_weights(self.weight_path)
        
        self.model = pretrained_model
"""