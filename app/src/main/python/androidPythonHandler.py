from PIL import Image

import cv2
import numpy as np
import bc_main as bc
import od_main as od
import u_net.lesion_detection as L
import Tools.filters as filters

class AndroidPythonHandler:
	
	def __init__(self):
		
		self.lesion_model = L.LesionDetection((640, 640), 6)
		self.fundus_image = None
		
		print ("AndroidPythonHandler Initiated")
	def setFundus(self, imageByte = None):
		
		if imageByte is not None:
			
			self.fundus_image = filters.imageByteArrayToImage(imageByte)
		else:
			print('setFundus: imageByte image not found')
		
	def identify_roi(self, imageByte = None):
		
		if imageByte is not None:
			
			fundus_image = filters.imageByteArrayToImage(imageByte)
			
			t, l, b, r   = filters.removeNonROI(fundus_image, threshold_offset = 0.5)
			fundus_image = fundus_image[t:b, l:r]
			
			self.fundus_image = fundus_image
			
			return filters.encodeImageToByteArray(fundus_image)
						
		else:
			print('identify_roi: imageByte image not found')
			
			return bytearray()
	
	def apply_RBV_seg(self):
		
		rbv_collection = dict()
		
		if self.fundus_image is not None:
			
			segresp = bc.runProcess(self.fundus_image)
			segresp = cv2.resize(segresp, (self.fundus_image.shape[1], self.fundus_image.shape[0]), interpolation=cv2.INTER_NEAREST)
			rbv_collection["bloodVesselMask"] = filters.encodeImageToByteArray(255-segresp)
		else:
			print('apply_RBV_seg: Fundus image not found')
			
		return rbv_collection
	
	def apply_OD_Loc(self, dl_assists = False):
		
		od_loc_collection = dict()
		
		if self.fundus_image is not None:
			
			if dl_assists:
				
				rgb_fundus = self.fundus_image.copy()
				
				preprocessed_fundus_image = self.lesion_model.image_preprocess(rgb_fundus)
				od_prediction             = self.lesion_model.prediction(preprocessed_fundus_image)[:,:,3]
				
				od_prediction  = cv2.resize((od_prediction*255).astype(np.uint8), (rgb_fundus.shape[1], rgb_fundus.shape[0]), interpolation=cv2.INTER_NEAREST)
				od_prediction  = cv2.cvtColor(od_prediction, cv2.COLOR_GRAY2RGB)
				
				rgb_fundus    = np.where(od_prediction<128, rgb_fundus, od_prediction)
				

			else:
				
				rgb_fundus = self.fundus_image
			
			circles, resizeFactorOD = od.runProcess(rgb_fundus)
			circleMask, centerMask  = od.drawODCircle((self.fundus_image.shape[0], self.fundus_image.shape[1]), circles, resizeFactorOD)

			od_loc_collection["opticCircleMask"] = filters.encodeImageToByteArray(255-circleMask)
			od_loc_collection["opticCenterMask"] = filters.encodeImageToByteArray(255-centerMask)
			
		else:
			print('apply_OD_Loc: Fundus image not found')
			
		return od_loc_collection
	
	def apply_lesion_seg(self):
		
		lession_collection = dict()
		
		if self.fundus_image is not None:
			
			preprocessed_fundus_image = self.lesion_model.image_preprocess(self.fundus_image)
			prediction                = self.lesion_model.prediction(preprocessed_fundus_image)
			
			for i in range(prediction.shape[2]):
				
				each_pred  = cv2.resize((prediction[:,:,i]*255).astype(np.uint8), (self.fundus_image.shape[1], self.fundus_image.shape[0]), interpolation=cv2.INTER_NEAREST)
				
				lession_collection["lesion_output_"+str(i)] = filters.encodeImageToByteArray(255-each_pred)
				
		else:
			print('apply_lesion_seg: Fundus image not found')
			
		return lession_collection


"""
def main():
	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)
	imageString = encodeImageToString(img_rgb)

	dictionary = mainPyAndroid(imageString = imageString, imageSeg = False, od_loc = True, lesion = False)

if __name__ == "__main__":
	main()
"""