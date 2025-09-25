import cv2
import numpy as np
import bc_main as bc
import od_main as od
#import u_net.lesion_detection as L
import os
import gc

_handler_instance = None

class AndroidPythonHandler:

	def __init__(self):
		
		print ("AndroidPythonHandler Initiated")
		print ("OS.PATH:", os.path.expanduser('~'))

	def apply_RBV_seg(self, fundus_bytes: bytes, height: int, width: int) -> bytes:
		"""
		fundus_bytes: bytes object from Android Mat (RGB 8-bit)
		height, width: dimensions of the fundus image
		Returns:
			rbv_mask: np.ndarray, dtype=np.uint8, binary mask 0/255
		"""
		rbv_mask = None
		temp_mat = None

		try:
			# Convert bytes → NumPy array
			fundus_image = np.frombuffer(fundus_bytes, dtype=np.uint8).reshape((height, width, 3))

			# Run RBV segmentation
			temp_mat = bc.runProcess(fundus_image)

			# Resize to original size
			rbv_mask = cv2.resize(temp_mat, (width, height), interpolation=cv2.INTER_NEAREST)

			# Ensure binary mask (invert for Android convention)
			rbv_mask = np.where(rbv_mask > 0, 0, 255).astype(np.uint8)
			rbv_mask = np.ascontiguousarray(rbv_mask)
			return bytearray(rbv_mask.tobytes())

		except Exception as e:
			print(f"Unexpected error in apply_RBV_seg: {e}")
			import traceback
			traceback.print_exc()
			return None

		finally:
			# Clear heavy variables
			del temp_mat
			del fundus_image
			gc.collect()

	def apply_OD_Loc(self, fundus_bytes: bytes, height: int, width: int) -> bytes:
		circleMask, centerMask = None, None
		fundus_image = None
		try:
			# Convert bytes → NumPy array
			fundus_image = np.frombuffer(fundus_bytes, dtype=np.uint8).reshape((height, width, 3))

			# Run OD detection
			circles, resizeFactorOD = od.runProcess(fundus_image)
			circleMask, centerMask = od.drawODCircle((height, width), circles, resizeFactorOD)

			# Make sure masks are binary
			circleMask = np.where(circleMask > 0, 0, 255).astype(np.uint8)
			centerMask = np.where(centerMask > 0, 0, 255).astype(np.uint8)

			#return circleMask.tobytes, centerMask.tobytes
			circleMask = np.ascontiguousarray(circleMask)
			centerMask = np.ascontiguousarray(centerMask)
			return bytearray(circleMask.tobytes()), bytearray(centerMask.tobytes())

		except Exception as e:
			print(f"Error in apply_OD_Loc: {e}")
			return None, None

		finally:
			# Clear heavy variables
			del fundus_image
			del circles
			del resizeFactorOD
			gc.collect()  # Hint Python to run garbage collection

	"""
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
	"""

def get_instance(): #following singleton pattern
	global _handler_instance
	if _handler_instance is None:
		_handler_instance = AndroidPythonHandler()
	return _handler_instance
"""
def main():
	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)
	imageString = encodeImageToString(img_rgb)

	dictionary = mainPyAndroid(imageString = imageString, imageSeg = False, od_loc = True, lesion = False)

if __name__ == "__main__":
	main()
"""
