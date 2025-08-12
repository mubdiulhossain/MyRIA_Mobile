from PIL import Image

import cv2
import numpy as np
import BCOSFIRE as bc
import od_main as od
import u_net.lesion_detection as L
import Tools.filters as filters

lesion_model = L.LesionDetection((640, 640), 6)

def mainPyAndroid(imageByte = None, imageSeg = True, od_loc = False, lesion = False):

	imageCollection = dict()

	img_rgb = filters.imageByteArrayToImage(imageByte)


	if imageSeg:

		_, _, segresp = bc.runProcess(img_rgb)

		segresp = (segresp*255).astype(np.uint8)
		segresp = cv2.resize(segresp, (img_rgb.shape[1], img_rgb.shape[0]), interpolation=cv2.INTER_NEAREST)


		imageCollection["bloodVesselMask"] = filters.encodeImageToByteArray(255-segresp)
		
	if od_loc:

		circles, resizeFactorOD = od.runProcess(img_rgb)

		circleMask, centerMask  = od.drawODCircle((img_rgb.shape[0], img_rgb.shape[1]), circles, resizeFactorOD)

		imageCollection["opticCircleMask"] = filters.encodeImageToByteArray(255-circleMask)
		imageCollection["opticCenterMask"] = filters.encodeImageToByteArray(255-centerMask)

	if lesion:

		fundus_image, roi_area, roi_area_shape = lesion_model.image_preprocess(img_rgb) #t, l, b, r 
		
		prediction = lesion_model.prediction(fundus_image)

		for i in range(prediction.shape[2]):
			blank_pred = np.zeros((img_rgb.shape[0], img_rgb.shape[1]), dtype = np.uint8)
			y_pred_roi = cv2.resize((prediction[:,:,i]*255).astype(np.uint8), (roi_area_shape[1], roi_area_shape[0]), interpolation = cv2.INTER_NEAREST)
			blank_pred[roi_area[0]:roi_area[1], roi_area[2]:roi_area[3]] = y_pred_roi
			each_pred  = cv2.resize(blank_pred, (img_rgb.shape[1], img_rgb.shape[0]), interpolation=cv2.INTER_NEAREST)
			imageCollection["lesion_output_"+str(i)] = filters.encodeImageToByteArray(255-each_pred)

	return imageCollection


"""
def main():
	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)
	imageString = encodeImageToString(img_rgb)

	dictionary = mainPyAndroid(imageString = imageString, imageSeg = False, od_loc = True, lesion = False)

if __name__ == "__main__":
	main()
"""