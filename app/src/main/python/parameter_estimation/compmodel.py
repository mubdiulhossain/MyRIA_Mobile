import numpy as np

from parameter_estimation.precision import Precision

def compmodel (x = None, model = None):
	
	p = Precision()
	prediction = dict()

	for key in model:

		pred_ = p.num2cell((x * model[key][1]) + model[key][0])
			
		prediction[key] = pred_

	#print (prediction)

	return prediction